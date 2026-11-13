"""Test Spring's manual NLP trigger against a disposable seeded V3 database.

Required environment variables:
NLP_TEST_DATABASE_URL, NLP_TEST_UPLOAD_ROOT, NLP_TEST_MODEL_CACHE,
NLP_TEST_SAMPLE_PDF and NLP_TEST_PORTAL_URL.
Spring's NLP_BASE_URL must point to host.docker.internal:NLP_TEST_PORT (default 18000).
"""

import argparse
import asyncio
import hashlib
import http.cookiejar
import io
import json
import os
import threading
import time
import urllib.error
import urllib.request
from pathlib import Path
from uuid import uuid4

import psycopg
from psycopg import sql
from pypdf import PdfWriter
from starlette.responses import JSONResponse
import uvicorn

from ask_lab.index_api import create_app
from ask_lab.index_job import PdfIndexer
from verify_postgres_search import add_document


class Portal:
    def __init__(self, url):
        self.url = url.rstrip("/")
        self.client = urllib.request.build_opener(
            urllib.request.ProxyHandler({}),
            urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()),
        )
        self.csrf = None

    def request(self, path, body=None):
        headers = {"Content-Type": "application/json"}
        if self.csrf:
            headers["X-CSRF-Token"] = self.csrf
        payload = None if body is None else json.dumps(body).encode()
        request = urllib.request.Request(self.url + path, data=payload, headers=headers)
        started = time.monotonic()
        try:
            response = self.client.open(request, timeout=20)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            payload = response.read()
            return {
                "http": response.status,
                "body": json.loads(payload) if payload else None,
                "seconds": round(time.monotonic() - started, 3),
            }

    def login(self, email="admin01@example.com", name="여도담"):
        config = self.request("/api/auth/config")
        assert config["http"] == 200, config
        self.csrf = config["body"]["csrfToken"]
        result = self.request("/api/auth/login", {"email": email, "name": name})
        assert result["http"] == 200, result
        config = self.request("/api/auth/config")
        assert config["http"] == 200, config
        self.csrf = config["body"]["csrfToken"]

    def poll(self, job_id):
        states = []
        deadline = time.monotonic() + 180
        while time.monotonic() < deadline:
            result = self.request("/api/admin/nlp/jobs/" + job_id)
            assert result["http"] == 200 and result["body"], result
            status = result["body"]["status"]
            if status not in states:
                states.append(status)
            if status in {"READY", "NO_TEXT", "FAILED"}:
                return {"states": states, **result}
            time.sleep(.2)
        raise TimeoutError("Index job did not reach a terminal status")


def fixture(connection, root, prefix, label, payload, exists=True):
    path = root / prefix / (label + ".pdf")
    if exists:
        path.write_bytes(payload)
    document_id = add_document(connection, prefix + "-" + label, status="QUEUED")
    connection.execute(
        "UPDATE documents SET storage_path = %s, file_name = %s WHERE id = %s",
        (f"{prefix}/{label}.pdf", label + ".pdf", document_id),
    )
    return {
        "documentId": str(document_id), "fileVersion": 1, "storagePath": f"{prefix}/{label}.pdf",
        "fileHash": hashlib.sha256(payload).hexdigest(), "fileSize": len(payload),
    }


def counts(connection, document_id):
    return connection.execute(
        """
        SELECT (SELECT count(*) FROM document_index_versions WHERE document_id = %s),
               (SELECT count(*) FROM document_chunks WHERE document_id = %s)
        """, (int(document_id), int(document_id)),
    ).fetchone()


def verify(connection, portal, root, sample, prefix):
    blank = io.BytesIO()
    writer = PdfWriter()
    writer.add_blank_page(72, 72)
    writer.write(blank)
    requests = {
        "normal": fixture(connection, root, prefix, "normal", sample),
        "missing": fixture(connection, root, prefix, "missing", sample, exists=False),
        "hash": dict(fixture(connection, root, prefix, "hash", sample), fileHash="0" * 64),
        "size": dict(fixture(connection, root, prefix, "size", sample), fileSize=len(sample) - 1),
        "no_text": fixture(connection, root, prefix, "no-text", blank.getvalue()),
        "rollback": fixture(connection, root, prefix, "rollback", sample),
    }
    expected = {
        "normal": ("READY", None), "missing": ("FAILED", "PDF_READ_FAILED"),
        "hash": ("FAILED", "PDF_HASH_MISMATCH"), "size": ("FAILED", "PDF_SIZE_MISMATCH"),
        "no_text": ("NO_TEXT", None), "rollback": ("FAILED", "INDEX_STORAGE_FAILED"),
    }
    constraint = sql.Identifier("nlp_test_rollback_" + requests["rollback"]["documentId"])
    connection.execute(sql.SQL(
        "ALTER TABLE document_chunks ADD CONSTRAINT {} CHECK (document_id <> {} OR page_no = 1)"
    ).format(constraint, sql.Literal(int(requests["rollback"]["documentId"]))))
    results = {}
    try:
        for label, body in requests.items():
            accepted = portal.request("/api/admin/nlp/index", body)
            assert accepted["http"] == 200 and accepted["body"]["jobId"], accepted
            job_id = accepted["body"]["jobId"]
            result = portal.poll(job_id)
            assert (result["body"]["status"], result["body"].get("message")) == expected[label], result
            row_counts = counts(connection, body["documentId"])
            if label == "normal":
                assert row_counts[0] == 1 and row_counts[1] > 1, row_counts
                assert result["body"]["chunkCount"] == row_counts[1], result
                assert result["body"]["pageCount"] >= 2, "Use a text PDF with at least two pages"
                assert isinstance(result["body"]["indexVersionId"], str), result
                index_id, = connection.execute(
                    "SELECT id FROM document_index_versions WHERE document_id = %s",
                    (int(body["documentId"]),),
                ).fetchone()
                assert result["body"]["indexVersionId"] == str(index_id), result
            else:
                assert row_counts == (0, 0), (label, row_counts)
            replay = portal.request("/api/admin/nlp/index", body)
            if expected[label][0] == "FAILED":
                assert replay["body"]["jobId"] != job_id, replay
                retried = portal.poll(replay["body"]["jobId"])
                assert (retried["body"]["status"], retried["body"].get("message")) == expected[label], retried
                assert counts(connection, body["documentId"]) == (0, 0)
            else:
                assert replay["body"]["jobId"] == job_id, replay
            results[label] = {
                "job_id": job_id, **result, "database_rows": row_counts,
                "replayed_job_id": replay["body"]["jobId"],
            }
    finally:
        connection.execute(sql.SQL("ALTER TABLE document_chunks DROP CONSTRAINT {}").format(constraint))
    viewer = Portal(portal.url)
    viewer.login("viewer01@example.com", "손지안")
    denied_submit = viewer.request("/api/admin/nlp/index", requests["normal"])
    denied_poll = viewer.request("/api/admin/nlp/jobs/" + results["normal"]["job_id"])
    for response in (denied_submit, denied_poll):
        assert response["http"] == 403 and response["body"]["error"]["code"] == "FORBIDDEN", response
    results["non_admin"] = {"submit": denied_submit, "poll": denied_poll}
    invalid_version = portal.request("/api/admin/nlp/index", requests["normal"] | {"fileVersion": 0})
    assert invalid_version["http"] == 422, invalid_version
    assert invalid_version["body"]["error"]["code"] == "VALIDATION_ERROR", invalid_version
    assert invalid_version["body"]["error"]["retryable"] is False, invalid_version
    results["portal_validation"] = invalid_version
    # PR #83 maps NLP 409/422 to retryable 503; preserve this observed follow-up.
    for label, change in (
        ("nlp_validation", {"storagePath": "../invalid.pdf"}),
        ("nlp_conflict", {"fileHash": "0" * 64}),
    ):
        response = portal.request("/api/admin/nlp/index", requests["normal"] | change)
        assert_service_unavailable(response)
        results[label] = response
    return results, requests["normal"]


def assert_service_unavailable(response):
    assert response["http"] == 503, response
    assert response["body"]["error"]["code"] == "SERVICE_UNAVAILABLE", response
    assert response["body"]["error"]["retryable"] is True, response


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    root = Path(os.environ["NLP_TEST_UPLOAD_ROOT"]).resolve(strict=True)
    prefix = "nlp-test-" + uuid4().hex[:10]
    (root / prefix).mkdir()
    sample = Path(os.environ["NLP_TEST_SAMPLE_PDF"]).read_bytes()
    database = os.environ["NLP_TEST_DATABASE_URL"]
    app = create_app(PdfIndexer(root, os.environ["NLP_TEST_MODEL_CACHE"], database))
    timeout_id = "timeout-" + uuid4().hex
    server_error_id = "server-error-" + uuid4().hex

    @app.middleware("http")
    async def inject_transport_errors(request, call_next):
        if request.url.path == "/jobs/" + timeout_id:
            await asyncio.sleep(12)
        if request.url.path == "/jobs/" + server_error_id:
            return JSONResponse({"detail": "TEST_FAILURE"}, status_code=503)
        return await call_next(request)

    server = uvicorn.Server(uvicorn.Config(
        app, host="127.0.0.1", port=int(os.environ.get("NLP_TEST_PORT", "18000")),
        log_level="error", ws="none",
    ))
    thread = threading.Thread(target=server.run, daemon=True)
    thread.start()
    portal = Portal(os.environ["NLP_TEST_PORTAL_URL"])
    try:
        deadline = time.monotonic() + 15
        while not server.started:
            assert thread.is_alive() and time.monotonic() < deadline, "NLP server startup failed"
            time.sleep(.05)
        portal.login()
        with psycopg.connect(database, autocommit=True, connect_timeout=5) as connection:
            results, normal = verify(connection, portal, root, sample, prefix)
        for label, job_id in (("unknown_job", uuid4().hex), ("nlp_503", server_error_id), ("timeout", timeout_id)):
            response = portal.request("/api/admin/nlp/jobs/" + job_id)
            if label == "unknown_job":
                assert response["http"] == 404 and response["body"]["error"]["code"] == "NOT_FOUND", response
                assert response["body"]["error"]["retryable"] is False, response
            else:
                assert_service_unavailable(response)
            if label == "timeout":
                assert response["seconds"] >= 9, response
            results[label] = response
    finally:
        server.should_exit = True
        thread.join(timeout=25)
    assert not thread.is_alive(), "NLP server shutdown failed"
    response = portal.request("/api/admin/nlp/jobs/" + uuid4().hex)
    assert_service_unavailable(response)
    results["nlp_stopped"] = response
    response = portal.request("/api/admin/nlp/index", normal)
    assert_service_unavailable(response)
    results["submit_while_nlp_stopped"] = response
    args.output.write_text(json.dumps(results, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"PASS: {len(results)} Spring failure and transport cases")


if __name__ == "__main__":
    main()
