"""Private Spring -> local E5 search, using a server-generated current DB scope."""
import hashlib
import json
import threading
from collections import OrderedDict
from typing import Annotated
import numpy as np
import psycopg
from pydantic import BaseModel, ConfigDict, Field, AfterValidator
from .baseline import privacy_warning
from .document_search_db import search_passages
from .embedding import MODEL_ID, REVISION
from .search_schema import edition_clause

def positive_database_id(value):
    if int(value) > 2**63-1:
        raise ValueError("ID out of range")
    return value

DatabaseId = Annotated[str, Field(pattern=r"^[1-9][0-9]{0,18}$"), AfterValidator(positive_database_id)]

class Example(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    intentId: DatabaseId
    question: str = Field(min_length=1, max_length=1000)

class SearchRequest(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    businessId: DatabaseId
    question: str = Field(min_length=1, max_length=1000)
    examples: list[Example] = Field(max_length=5000)
    allowedDocumentIds: list[DatabaseId] = Field(max_length=5000)

class PrepareRequest(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    businessId: DatabaseId
    examples: list[Example] = Field(max_length=5000)

class AskSearch:
    def __init__(self, indexer, supplies_expansion_enabled=False):
        self.indexer = indexer
        # Experimental strategy: off unless an isolated experiment explicitly enables it.
        self.supplies_expansion_enabled = supplies_expansion_enabled
        from .supplies_expansion import configured_rules
        self.expansion_rules = configured_rules() if supplies_expansion_enabled else None
        # 검색과 예시 준비가 이 잠금을 공유하므로 예시 재임베딩 중에는 질문 처리가 대기한다.
        self.lock = threading.Lock()
        self.cache = OrderedDict()

    def _prepare_locked(self, business_id, rows):
        fingerprint = hashlib.sha256(json.dumps(rows, sort_keys=True, ensure_ascii=False).encode()).hexdigest()
        key = (business_id, fingerprint)
        encoder = self.indexer.encoder if rows else None
        if rows and key not in self.cache:
            vectors = encoder.encode(["query: " + r["question"] for r in rows],
                normalize_embeddings=True, batch_size=16, show_progress_bar=False, convert_to_numpy=True, prompt="")
            if not np.isfinite(vectors).all():
                raise ValueError("Invalid example vectors")
            self.cache[key] = vectors
            while len(self.cache) > 8:
                self.cache.popitem(last=False)
        if rows:
            self.cache.move_to_end(key)
        return fingerprint, key, encoder

    def prepare(self, request):
        # Immutable cache entries are not publication. A rolled-back DB snapshot is never requested by Spring.
        with self.lock:
            fingerprint, _key, _encoder = self._prepare_locked(request.businessId, [r.model_dump() for r in request.examples])
        return {"contentVersion": fingerprint}

    def __call__(self, request):
        if privacy_warning(request.question):
            from fastapi import HTTPException
            raise HTTPException(422, detail="PERSONAL_DATA_DETECTED")
        rows = [row.model_dump() for row in request.examples]
        with self.lock:
            fingerprint, key, encoder = self._prepare_locked(request.businessId, rows)
            best = {}
            query = None
            if rows or request.allowedDocumentIds:
                encoder = encoder if encoder is not None else self.indexer.encoder
                from .supplies_expansion import expansion_for, supported_intent_ids
                decision = expansion_for(request.question, self.expansion_rules) if self.supplies_expansion_enabled else None
                support_ids = supported_intent_ids(rows, self.expansion_rules) if decision is not None and decision.suffix else set()
                queries = ["query: " + request.question]
                if support_ids:
                    queries.append("query: " + request.question + " " + decision.suffix)
                vectors = encoder.encode(queries, normalize_embeddings=True,
                    show_progress_bar=False, convert_to_numpy=True, prompt="")
                # Preserve original query scores. Auxiliary evidence may only raise the
                # unique supplies intent anchored in the supplied active examples.
                query = vectors[0]
                if len(queries) > 1:
                    auxiliary = vectors[1]
                    if not np.isfinite(auxiliary).all():
                        raise ValueError("Invalid expanded query vector")
                else:
                    auxiliary = None
                if not np.isfinite(query).all():
                    raise ValueError("Invalid query vector")
            if rows:
                for row, raw in zip(rows, self.cache[key] @ query):
                    score = float(raw)
                    if not np.isfinite(score): raise ValueError("Invalid score")
                    if score > 0:
                        best[row["intentId"]] = max(best.get(row["intentId"], 0), min(score, 1.0))
                if auxiliary is not None:
                    for row, raw in zip(rows, self.cache[key] @ auxiliary):
                        if row['intentId'] not in support_ids:
                            continue
                        score = float(raw)
                        if not np.isfinite(score): raise ValueError("Invalid expanded score")
                        if score > 0:
                            best[row['intentId']] = max(best.get(row['intentId'], 0), min(score, 1.0))
        passages = []
        if request.allowedDocumentIds:
            with psycopg.connect(self.indexer.database_url, connect_timeout=5) as db:
                # Recheck business, active status and current pointer in the owning DB too.
                ids = [int(value) for value in request.allowedDocumentIds]
                allowed = [row[0] for row in db.execute("""SELECT d.id FROM documents d WHERE business_id=%s
                    AND active AND d.id=ANY(%s::bigint[]) AND current_index_version_id IS NOT NULL
                    AND file_removed_at IS NULL AND source_type='FILE'
                    """ + edition_clause(db),
                    (int(request.businessId), ids)).fetchall()]
                passages = search_passages(db, query, allowed, limit=6)
        if any(not np.isfinite(float(row["cosine_distance"])) for row in passages):
            raise ValueError("Invalid passage score")
        return {"intents":[{"intentId":key,"score":score} for key,score in sorted(best.items(),key=lambda x:(-x[1],x[0]))[:3]],
            "passages":[{"documentId":row["document_id"],"indexVersionId":row["index_version_id"],
                "page":row["page_no"],"chunkNo":row["chunk_no"],"excerpt":row["excerpt"],"score":min(1.0,max(0.0,1.0-float(row["cosine_distance"])))}
                for row in passages if float(row["cosine_distance"]) < 1],
            "modelVersion":MODEL_ID+"@"+REVISION,"contentVersion":fingerprint}
