"""Run V3 search regressions in PostgreSQL and roll back all fixture rows.

Set NLP_TEST_DATABASE_URL to a seeded development V3 database.
Run from nlp with PYTHONPATH=. python tests/verify_postgres_search.py --output result.json.
"""

import argparse
import json
import math
import os
from pathlib import Path

import psycopg

from ask_lab.document_search_db import EXACT_PASSAGE_QUERY, search_passages
from ask_lab.embedding import MODEL_ID, REVISION


def add_document(connection, title, business="BIZ1", status="READY", active=True):
    row = connection.execute(
        """
        INSERT INTO documents (
            title, business_id, document_type_id, effective_date, source_type,
            storage_path, file_name, index_status, created_by, active
        )
        SELECT %s, b.id, t.id, DATE '2026-01-01', 'FILE', %s, %s, %s, u.id, %s
        FROM businesses b, document_types t, users u
        WHERE b.code = %s AND t.code = 'DT1' AND u.email = 'admin01@example.com'
        RETURNING id
        """,
        (title, title + ".pdf", title + ".pdf", status, active, business),
    ).fetchone()
    if row is None:
        raise ValueError("Development seed BIZ1/BIZ2, DT1 and admin01@example.com is required")
    return row[0]


def add_index(connection, document_id, version, passages, completed=True, revision=REVISION):
    index_id, = connection.execute(
        """
        INSERT INTO document_index_versions (
            document_id, file_version, embedding_model, embedding_model_revision,
            embedding_dim, page_count, chunk_count, completed_at
        )
        VALUES (%s, %s, %s, %s, 384, 1, %s, CASE WHEN %s THEN now() END)
        RETURNING id
        """,
        (document_id, version, MODEL_ID, revision, len(passages), completed),
    ).fetchone()
    for number, (text, cosine) in enumerate(passages, 1):
        vector = [cosine, math.sqrt(1 - cosine**2)] + [0.0] * 382
        connection.execute(
            """
            INSERT INTO document_chunks (
                index_version_id, document_id, page_no, chunk_no, excerpt,
                start_offset, end_offset, token_count, embedding
            )
            VALUES (%s, %s, 1, %s, %s, 0, %s, 1, %s::vector)
            """,
            (index_id, document_id, number, text, len(text), json.dumps(vector)),
        )
    return index_id


def point(connection, document_id, index_id, status="READY"):
    connection.execute(
        "UPDATE documents SET current_index_version_id = %s, index_status = %s WHERE id = %s",
        (index_id, status, document_id),
    )


def verify(connection):
    query = [1.0] + [0.0] * 383
    results = {}

    def expect(label, document_ids, excerpts, limit=5):
        rows = search_passages(connection, query, document_ids, limit=limit)
        assert [row["excerpt"] for row in rows] == excerpts, (label, rows)
        assert all(int(row["document_id"]) in document_ids for row in rows)
        results[label] = rows
        return rows

    document = add_document(connection, "nl08-search-a", status="PROCESSING")
    old = add_index(connection, document, 1, [("old-first", .8), ("old-tie", .8), ("old-last", .6)])
    new = add_index(connection, document, 2, [("new-first", .7), ("new-last", .5)])
    point(connection, document, old, "PROCESSING")
    neighbor = add_document(connection, "nl08-search-b")
    point(connection, neighbor, add_index(connection, neighbor, 1, [("neighbor-first", .9), ("neighbor-last", .4)]))
    other_business = add_document(connection, "nl08-other-business", business="BIZ2")
    point(connection, other_business, add_index(connection, other_business, 1, [("other-business", 1)]))
    other_scope = add_document(connection, "nl08-other-scope")
    point(connection, other_scope, add_index(connection, other_scope, 1, [("other-scope", 1)]))
    scope = [document, neighbor]
    old_result = ["neighbor-first", "old-first", "old-tie", "old-last", "neighbor-last"]
    rows = expect("scoped_top5_while_replacing", scope, old_result)
    assert rows[1]["title"] == "nl08-search-a"
    assert (rows[1]["page_no"], rows[1]["start_offset"], rows[1]["end_offset"]) == (1, 0, len("old-first"))
    assert rows[1]["index_version_id"] == str(old)
    expect("empty_scope", [], [])
    expect("narrow_scope_and_limit", [neighbor], ["neighbor-first"], limit=1)
    point(connection, document, old, "FAILED")
    expect("failed_replacement_keeps_old", scope, old_result)
    point(connection, document, new)
    new_result = ["neighbor-first", "new-first", "new-last", "neighbor-last"]
    rows = expect("switched_pointer_only_new", scope, new_result)
    assert rows[1]["index_version_id"] == str(new)

    pending = add_document(connection, "nl08-pending", status="QUEUED")
    add_index(connection, pending, 1, [("unpublished", 1)])
    no_text = add_document(connection, "nl08-no-text", status="NO_TEXT")
    failed = add_document(connection, "nl08-first-failed", status="FAILED")
    inactive = add_document(connection, "nl08-inactive", active=False)
    point(connection, inactive, add_index(connection, inactive, 1, [("inactive", 1)]))
    removed = add_document(connection, "nl08-removed")
    point(connection, removed, add_index(connection, removed, 1, [("removed", 1)]))
    connection.execute("UPDATE documents SET file_removed_at = now(), storage_path = NULL WHERE id = %s", (removed,))
    expect("inactive_removed_and_no_pointer", scope + [pending, no_text, failed, inactive, removed], new_result)
    incomplete = add_document(connection, "nl08-incomplete")
    point(connection, incomplete, add_index(connection, incomplete, 1, [("incomplete", 1)], completed=False))
    foreign_model = add_document(connection, "nl08-other-model")
    point(connection, foreign_model, add_index(connection, foreign_model, 1, [("other-model", 1)], revision="old"))
    expect("only_completed_matching_model", scope + [incomplete, foreign_model], new_result)
    connection.execute("CREATE INDEX nlp_test_hnsw_search ON document_chunks USING hnsw (embedding vector_cosine_ops)")
    connection.execute("SET LOCAL enable_seqscan = off")
    plan, = connection.execute(
        "EXPLAIN (FORMAT JSON) " + EXACT_PASSAGE_QUERY,
        (json.dumps(query), scope, MODEL_ID, REVISION, 5),
    ).fetchone()
    assert "nlp_test_hnsw_search" not in json.dumps(plan), plan
    expect("exact_baseline_with_hnsw_present", scope, new_result)
    return results


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    with psycopg.connect(os.environ["NLP_TEST_DATABASE_URL"], connect_timeout=5) as connection:
        version, = connection.execute("SHOW server_version").fetchone()
        pgvector, = connection.execute("SELECT extversion FROM pg_extension WHERE extname = 'vector'").fetchone()
        try:
            cases = verify(connection)
        finally:
            connection.rollback()
        result = {"postgres": version, "pgvector": pgvector, "fixture_rows_rolled_back": True, "cases": cases}
    if args.output:
        args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"PASS: {len(cases)} native PostgreSQL search cases, fixture rows rolled back")


if __name__ == "__main__":
    main()
