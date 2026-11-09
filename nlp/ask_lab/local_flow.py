"""One-question offline candidate/target flow. Not an HTTP AskResult or authority.

Registered Q&A is reference material, never an assertion about a user's case.
No threshold, new training data, condition inference, logging or DB IDs are added.
"""
import hashlib
import json
import math
import secrets
from dataclasses import dataclass
from pathlib import Path

from .audit import audit, digest, internal_path
from .baseline import privacy_warning


def fingerprint(value):
    raw = json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(raw.encode()).hexdigest()


@dataclass(frozen=True)
class LocalScope:
    """Explicit offline fixture, not authentication or business authorization."""
    content_version: str
    intent_keys: frozenset
    qa_keys: frozenset
    doc_ids: frozenset
    screen_paths: frozenset

    @property
    def fingerprint(self):
        return fingerprint({"version": self.content_version, "intents": sorted(self.intent_keys),
                            "qa": sorted(self.qa_keys), "docs": sorted(self.doc_ids),
                            "screens": sorted(self.screen_paths)})


class LocalCatalog:
    def __init__(self, pack, document_search):
        self.pack = Path(pack).resolve()
        self.report, self.tables = audit(self.pack)
        if self.report["errors"]:
            raise ValueError("Invalid source pack")
        self.document_search = document_search
        self.intents = {r["intent_key"]: dict(r) for r in self.tables["intents"]}
        self.qa = {r["qa_key"]: dict(r) for r in self.tables["qa"]}
        self.documents = {d["document_title"]: dict(d) for d in document_search.manifest["catalog"]}
        if len(self.documents) != len(document_search.manifest["catalog"]):
            raise ValueError("Duplicate document title")
        self.manifest = dict(self.report["manifest"])
        self.content_version = fingerprint({"source_files": self.manifest,
                                            "document_index": document_search.version})
        # Bind the source catalog and the saved PDF index. Reordered/changed rows
        # must not silently reuse D01-D04 from a different catalog.
        if set(self.documents) != {d["title"] for d in self.tables["documents"]}:
            raise ValueError("Source/index catalog mismatch")
        self.document_manifest = dict(document_search.manifest["files"])
        for row in self.tables["documents"]:
            saved = self.documents[row["title"]]
            if row["file"] != saved["file"] or row["business"] != saved["business_raw"]:
                raise ValueError("Source/index document metadata mismatch")
            if row["file"] and digest(self.pack / "08_문서" / row["file"]) != saved["pdf_sha256"]:
                raise ValueError("Source/index PDF version mismatch")

    def validate(self, scope):
        if not isinstance(scope, LocalScope):
            raise PermissionError("Explicit fixture scope required")
        if scope.content_version != self.content_version:
            raise ValueError("Stale source scope")
        if (not scope.intent_keys <= self.intents.keys() or not scope.qa_keys <= self.qa.keys()
                or not scope.doc_ids <= {d["doc_id"] for d in self.documents.values()
                                          if d["status"] == "EXTRACTED"}
                or not scope.screen_paths <= {i["target"] for i in self.intents.values()
                                              if i["target_type"] == "SCREEN"}):
            raise PermissionError("Unknown scope member")
        # Fail closed until a NEW catalog/ranker/index instance has been prepared.
        # This is stale-result protection, not an administrator update transaction.
        if any(digest(self.pack / name) != sha for name, sha in self.manifest.items()):
            raise ValueError("Source changed; rebuild required")
        if hasattr(self.document_search, "path"):
            index = self.document_search.path
            if (digest(index / "manifest.json") != self.document_search.version
                    or any(digest(index / name) != sha for name, sha in self.document_manifest.items())):
                raise ValueError("Document index changed; reload required")

    def qa_reference(self, key, scope):
        if key not in scope.qa_keys:
            raise PermissionError("Q&A not in scope")
        qa = self.qa[key]
        doc = self.documents[qa["source_doc"]]
        if doc["doc_id"] not in scope.doc_ids:
            raise PermissionError("Q&A source not in scope")
        page = int(qa["source_page"])
        if doc["status"] != "EXTRACTED" or not 1 <= page <= doc["page_count"]:
            raise ValueError("Q&A source not ready or page invalid")
        return {"qa_key": key, "question": qa["question"], "text": qa["answer"],
                "source": {"doc_id": doc["doc_id"], "title": doc["document_title"],
                           "page": page, "pdf_sha256": doc["pdf_sha256"]}}


class LocalQuestionFlow:
    """Single pending question. Ticket belongs only to this in-memory instance.

    The backend must later supply real ownership, expiry, persistence and current
    permissions. This local ticket is NOT logId and must not be used as an API ID.
    """
    def __init__(self, catalog, ranker_factory, condition_resolver=None):
        self.catalog = catalog
        self.ranker_factory = ranker_factory
        self.condition_resolver = condition_resolver
        self.pending = None
        self.ranker = None
        self.ranker_scope = None

    def begin(self, question, scope):
        self.pending = None
        if privacy_warning(question):
            return {"status": "PRIVACY_WARNING", "candidates": []}
        if not question.strip() or len(question) > 1000:
            raise ValueError("Invalid question")
        self.catalog.validate(scope)
        if not scope.intent_keys:
            return {"status": "ACCESS_DENIED", "candidates": []}
        if self.ranker is None or self.ranker_scope != scope.fingerprint:
            examples = [r for r in self.catalog.tables["examples"] if r["intent_key"] in scope.intent_keys]
            self.ranker = self.ranker_factory(examples)
            self.ranker_scope = scope.fingerprint
        encoder = getattr(self.ranker, "encoder", None)
        if encoder is not None and len(encoder.tokenizer.encode("query: " + question, truncation=False)) > encoder.max_seq_length:
            raise ValueError("Question would be truncated")
        ranked = self.ranker(question)
        candidates, seen = [], set()
        for item in ranked:
            key, score = item["intent_key"], float(item["score"])
            if key not in scope.intent_keys or not math.isfinite(score):
                raise ValueError("Invalid/out-of-scope ranker output")
            if key not in seen and len(candidates) < 3:
                seen.add(key)
                candidates.append({"intent_key": key, "name": self.catalog.intents[key]["name"], "score": score})
        if not candidates:
            return {"status": "NO_CANDIDATES", "candidates": [],
                    "reason": "No retrieval candidates; not proof of missing regulation"}
        ticket = secrets.token_urlsafe(24)
        self.pending = (ticket, question, scope.fingerprint, frozenset(seen))
        return {"status": "CANDIDATES", "ticket": ticket, "candidates": candidates,
                "reference_only": True, "content_version": self.catalog.content_version}

    def select(self, ticket, intent_key, scope):
        pending, self.pending = self.pending, None
        if pending is None or not secrets.compare_digest(ticket, pending[0]):
            raise PermissionError("Unknown/consumed local ticket")
        self.catalog.validate(scope)
        if scope.fingerprint != pending[2] or intent_key not in pending[3]:
            raise PermissionError("Scope changed or selection not offered")
        intent = self.catalog.intents[intent_key]
        common = {"intent_key": intent_key, "reference_only": True,
                  "content_version": self.catalog.content_version}
        # No keyword-driven condition override. Sidecar concept proposals have not
        # been human-reviewed for runtime use. Preserve this as an explicit hold.
        if intent_key in ("expense", "business_trip"):
            if self.condition_resolver is not None:
                return self.condition_resolver.resolve(pending[1], intent_key, self.catalog, scope)
            return {**common, "status": "REVIEW_REQUIRED", "reason": "Condition/target policy not approved",
                    "default_target": intent["target"],
                    "note": "Default Q&A is not returned; QA-10b/overseas branch remains unresolved"}
        if intent["target_type"] == "QA":
            reference = self.catalog.qa_reference(intent["target"], scope)
            return {**common, "status": "QA_REFERENCE", "qa_reference": reference,
                    "note": "Registered reference, not a confirmed answer about this user's circumstances"}
        if intent["target_type"] == "DOC":
            doc = self.catalog.documents[intent["target"]]
            if doc["doc_id"] not in scope.doc_ids:
                raise PermissionError("Document not in scope")
            result = self.catalog.document_search.search(pending[1], [doc["doc_id"]],
                                                         self.catalog.document_search.version)
            if result["status"] != "RELATED_PASSAGES":
                raise RuntimeError("Document retrieval unavailable; not no-answer")
            return {**common, "status": "DOCUMENT_REFERENCES", "passages": result["results"]}
        if intent["target_type"] == "SCREEN":
            path = intent["target"]
            if not internal_path(path) or path not in scope.screen_paths:
                raise PermissionError("Screen path not allowed")
            return {**common, "status": "SCREEN_REFERENCE", "screen_path": path,
                    "note": "Relative registered path; backend access and BASE_PATH integration pending"}
        raise ValueError("Unknown target type")
