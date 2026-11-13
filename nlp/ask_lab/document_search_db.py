"""Exact V3 passage search within a document scope authorized by the caller."""

import json

import numpy as np
from psycopg.rows import dict_row

from .documents import validate_vectors
from .embedding import MODEL_ID, REVISION


EXACT_PASSAGE_QUERY = """
SELECT d.id::text AS document_id, d.title, v.id::text AS index_version_id,
       c.page_no, c.chunk_no, c.excerpt, c.start_offset, c.end_offset,
       (c.embedding <=> %s::vector) + 0 AS cosine_distance
FROM documents d
JOIN document_index_versions v
    ON v.id = d.current_index_version_id AND v.document_id = d.id
JOIN document_chunks c
    ON c.index_version_id = v.id AND c.document_id = d.id
WHERE d.id = ANY(%s::bigint[])
  AND d.active AND d.source_type = 'FILE' AND d.file_removed_at IS NULL
  AND v.completed_at IS NOT NULL
  AND v.embedding_model = %s AND v.embedding_model_revision = %s AND v.embedding_dim = 384
ORDER BY cosine_distance, c.id
LIMIT %s
"""


def search_passages(connection, query_vector, allowed_document_ids, *, limit=5):
    """Return passages for server-authorized bigint IDs using a fixed E5 query vector."""
    if type(limit) is not int or limit <= 0:
        raise ValueError("limit must be a positive integer")
    document_ids = list(allowed_document_ids)
    if any(type(document_id) is not int or not 0 < document_id < 2**63 for document_id in document_ids):
        raise ValueError("allowed_document_ids must contain positive bigint IDs")
    if not document_ids:
        return []

    query = np.asarray([query_vector], dtype=np.float32)
    validate_vectors(query, 1)
    vector = json.dumps(query[0].tolist(), allow_nan=False)
    with connection.cursor(row_factory=dict_row) as cursor:
        # The distance expression with + 0 keeps this baseline exact if HNSW is added later.
        cursor.execute(EXACT_PASSAGE_QUERY, (vector, document_ids, MODEL_ID, REVISION, limit))
        return cursor.fetchall()
