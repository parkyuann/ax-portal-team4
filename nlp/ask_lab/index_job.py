"""Build one PDF index and commit it to the portal's Flyway V3 schema."""

import hashlib
import io
import json
from functools import cached_property
from pathlib import Path

import psycopg
from pydantic import BaseModel, ConfigDict, Field, field_validator
from pypdf import PdfReader

from .documents import encode_pages, load_encoder
from .embedding import MODEL_ID, REVISION

EMBEDDING_DIMENSION = 384
MAX_PDF_BYTES = 20_000_000


class IndexRequest(BaseModel):
    model_config = ConfigDict(strict=True, extra="forbid", frozen=True)

    document_id: str = Field(alias="documentId", pattern=r"^[1-9][0-9]{0,18}$")
    file_version: int = Field(alias="fileVersion", gt=0, le=2**31 - 1)
    storage_path: str = Field(alias="storagePath", min_length=1, max_length=500)
    file_hash: str = Field(alias="fileHash", pattern=r"^[0-9a-f]{64}$")
    file_size: int = Field(alias="fileSize", gt=0, le=MAX_PDF_BYTES)

    @field_validator("document_id")
    @classmethod
    def validate_id(cls, value):
        if int(value) > 2**63 - 1:
            raise ValueError("documentId is outside bigint range")
        return value

    @field_validator("storage_path")
    @classmethod
    def validate_path(cls, value):
        if (
            any(part in ("", ".", "..") or part.endswith((" ", ".")) for part in value.split("/"))
            or any(character in "\\:" or ord(character) < 32 for character in value)
            or not value.lower().endswith(".pdf")
        ):
            raise ValueError("storagePath must be an upload-relative PDF path")
        return value


class IndexFailure(Exception):
    """A stable internal API error code without filesystem or database details."""


def read_pdf(request, uploads):
    try:
        path = (uploads / request.storage_path).resolve(strict=True)
        if not path.is_relative_to(uploads):
            raise IndexFailure("INVALID_STORAGE_PATH")
        if not path.is_file():
            raise IndexFailure("PDF_READ_FAILED")
        with path.open("rb") as file:
            payload = file.read(request.file_size + 1)
    except (OSError, RuntimeError) as error:
        raise IndexFailure("PDF_READ_FAILED") from error
    if len(payload) != request.file_size:
        raise IndexFailure("PDF_SIZE_MISMATCH")
    if hashlib.sha256(payload).hexdigest() != request.file_hash:
        raise IndexFailure("PDF_HASH_MISMATCH")
    try:
        reader = PdfReader(io.BytesIO(payload), strict=True)
        return [page.extract_text() or "" for page in reader.pages]
    except Exception as error:
        raise IndexFailure("PDF_EXTRACTION_FAILED") from error


def store_index(database_url, request, page_count, chunks, vectors):
    document_id = int(request.document_id)
    metadata = (request.file_hash, MODEL_ID, REVISION, EMBEDDING_DIMENSION, page_count, len(chunks))
    with psycopg.connect(database_url, connect_timeout=5) as connection:
        document = connection.execute(
            """
            SELECT COALESCE(pending_file_version, file_version),
                   COALESCE(pending_file_hash, file_hash)
            FROM documents
            WHERE id = %s AND source_type = 'FILE' AND file_removed_at IS NULL
            FOR SHARE
            """,
            (document_id,),
        ).fetchone()
        if document is None:
            raise IndexFailure("INDEX_DOCUMENT_NOT_FOUND")
        if document[0] != request.file_version or document[1] not in (None, request.file_hash):
            raise IndexFailure("INDEX_DOCUMENT_VERSION_MISMATCH")

        inserted = connection.execute(
            """
            INSERT INTO document_index_versions (
                document_id, file_version, file_hash, embedding_model, embedding_model_revision, embedding_dim
            ) VALUES (%s, %s, %s, %s, %s, %s)
            ON CONFLICT (document_id, file_version) DO NOTHING
            RETURNING id
            """,
            (document_id, request.file_version, *metadata[:4]),
        ).fetchone()
        if inserted is None:
            existing = connection.execute(
                """
                SELECT v.id, v.file_hash, v.embedding_model, v.embedding_model_revision,
                       v.embedding_dim, v.page_count, v.chunk_count, v.completed_at,
                       (SELECT count(*) FROM document_chunks c
                        WHERE c.index_version_id = v.id AND c.document_id = v.document_id)
                FROM document_index_versions v
                WHERE v.document_id = %s AND v.file_version = %s
                FOR UPDATE
                """,
                (document_id, request.file_version),
            ).fetchone()
            if existing is None or existing[1:7] != metadata or existing[7] is None or existing[8] != len(chunks):
                raise IndexFailure("INDEX_VERSION_CONFLICT")
            index_id = existing[0]
        else:
            index_id = inserted[0]
            with connection.cursor() as cursor:
                cursor.executemany(
                    """
                    INSERT INTO document_chunks (
                        index_version_id, document_id, page_no, chunk_no, excerpt,
                        start_offset, end_offset, token_count, embedding
                    ) VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s::vector)
                    """,
                    [
                        (index_id, document_id, chunk["page"], int(chunk["chunk_id"].rsplit(":c", 1)[1]),
                         chunk["text"], chunk["start"], chunk["end"], chunk["token_count"],
                         json.dumps(vector.tolist(), separators=(",", ":"), allow_nan=False))
                        for chunk, vector in zip(chunks, vectors, strict=True)
                    ],
                )
            completed = connection.execute(
                """
                UPDATE document_index_versions
                SET page_count = %s, chunk_count = %s, completed_at = now()
                WHERE id = %s
                """,
                (page_count, len(chunks), index_id),
            )
            if completed.rowcount != 1:
                raise IndexFailure("INDEX_STORAGE_FAILED")
    # The connection context commits before an index ID can reach a READY response.
    return str(index_id)


class PdfIndexer:
    def __init__(self, uploads, cache, database_url):
        self.uploads = Path(uploads).resolve(strict=True)
        if not self.uploads.is_dir():
            raise ValueError("NLP_UPLOAD_ROOT must name a directory")
        self.cache = Path(cache)
        self.database_url = database_url

    @cached_property
    def encoder(self):
        return load_encoder(self.cache, "cpu", threads=4)[0]

    def __call__(self, request):
        texts = read_pdf(request, self.uploads)
        if not any(text.strip() for text in texts):
            return {"status": "NO_TEXT", "pageCount": len(texts)}
        if any(not text.strip() for text in texts):
            raise IndexFailure("PARTIAL_TEXT_REVIEW_REQUIRED")
        pages = [
            {
                "doc_id": request.document_id, "document_title": "", "business_raw": "",
                "document_version": request.file_hash, "pdf_sha256": request.file_hash,
                "page": number, "text": text, "text_sha256": hashlib.sha256(text.encode()).hexdigest(),
            }
            for number, text in enumerate(texts, 1)
        ]
        chunks, vectors = encode_pages(pages, self.encoder)
        index_id = store_index(self.database_url, request, len(pages), chunks, vectors)
        return {
            "status": "READY",
            "indexVersionId": index_id,
            "chunkCount": len(chunks),
            "pageCount": len(pages),
            "embeddingModel": MODEL_ID,
            "embeddingModelRevision": REVISION,
            "embeddingDim": EMBEDDING_DIMENSION,
        }
