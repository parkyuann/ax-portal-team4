"""Retry contract checks; requires requirements-index-api.txt, no model or DB.

Run from nlp: python tests/verify_index_retry.py
"""

import http.client
import json
import socket
import threading
import time
import unittest
from concurrent.futures import ThreadPoolExecutor
from unittest.mock import Mock

import uvicorn
from fastapi import HTTPException

from ask_lab.index_api import IndexJobs, create_app
from ask_lab.index_job import IndexFailure, IndexRequest


PAYLOAD = {
    "documentId": "1", "fileVersion": 1, "storagePath": "retry.pdf",
    "fileHash": "a" * 64, "fileSize": 10,
}


class RetryTests(unittest.TestCase):
    def setUp(self):
        self.request = IndexRequest(**PAYLOAD)
        self.executor = Mock()  # Keep jobs queued until the test explicitly runs them.
        self.indexer = Mock(return_value={"status": "READY", "indexVersionId": "17"})
        self.jobs = IndexJobs(self.indexer, self.executor)

    def test_nonfailed_states_reuse_job(self):
        for status in ("QUEUED", "PROCESSING", "READY", "NO_TEXT"):
            with self.subTest(status=status):
                job = self.jobs.accept(self.request)
                self.jobs.jobs[job["jobId"]]["status"] = status
                self.assertEqual(self.jobs.accept(self.request)["jobId"], job["jobId"])
        self.executor.submit.assert_called_once()

    def test_failed_job_runs_again_and_preserves_old_status(self):
        first = self.jobs.accept(self.request)
        self.indexer.side_effect = IndexFailure("INDEX_STORAGE_FAILED")
        self.jobs.run(self.request, first["jobId"])
        second = self.jobs.accept(self.request)
        self.assertNotEqual(first["jobId"], second["jobId"])
        self.assertEqual(second["status"], "QUEUED")
        self.assertNotIn("errorCode", second)
        self.assertEqual(self.jobs.poll(first["jobId"])["status"], "FAILED")
        self.indexer.side_effect = None
        self.jobs.run(self.request, second["jobId"])
        self.assertEqual(self.jobs.poll(second["jobId"])["indexVersionId"], "17")
        self.assertEqual(self.jobs.accept(self.request)["jobId"], second["jobId"])
        self.assertEqual(self.executor.submit.call_count, 2)

    def test_conflicting_metadata_is_rejected_even_after_failure(self):
        first = self.jobs.accept(self.request)
        self.jobs.jobs[first["jobId"]]["status"] = "FAILED"
        for field, value in (("fileHash", "b" * 64), ("fileSize", 11),
                             ("storagePath", "other.pdf")):
            with self.subTest(field=field), self.assertRaises(HTTPException) as raised:
                self.jobs.accept(IndexRequest(**(PAYLOAD | {field: value})))
            self.assertEqual(raised.exception.status_code, 409)
        self.executor.submit.assert_called_once()

    def test_concurrent_retry_creates_only_one_new_job(self):
        first = self.jobs.accept(self.request)
        self.jobs.jobs[first["jobId"]]["status"] = "FAILED"
        with ThreadPoolExecutor(max_workers=8) as callers:
            retries = list(callers.map(lambda _: self.jobs.accept(self.request), range(32)))
        self.assertEqual(len({job["jobId"] for job in retries}), 1)
        self.assertNotEqual(retries[0]["jobId"], first["jobId"])
        self.assertEqual(self.executor.submit.call_count, 2)

    def test_retry_limit_belongs_to_portal(self):
        ids = set()
        for _ in range(3):
            job = self.jobs.accept(self.request)
            ids.add(job["jobId"])
            self.jobs.jobs[job["jobId"]]["status"] = "FAILED"
        self.assertEqual(len(ids), 3)

    def test_unknown_job_is_404(self):
        with self.assertRaises(HTTPException) as raised:
            self.jobs.poll("missing")
        self.assertEqual(raised.exception.status_code, 404)
        self.assertEqual(raised.exception.detail, "INDEX_JOB_NOT_FOUND")


class HttpRetryTests(unittest.TestCase):
    def test_both_routes_share_retry_status_and_404_contract(self):
        indexer = Mock(side_effect=[IndexFailure("INDEX_STORAGE_FAILED"),
                                   {"status": "READY", "indexVersionId": "17"}])
        with socket.socket() as listener:
            listener.bind(("127.0.0.1", 0))
            listener.listen(16)
            server = uvicorn.Server(uvicorn.Config(create_app(indexer), log_level="error"))
            thread = threading.Thread(target=server.run, kwargs={"sockets": [listener]}, daemon=True)
            thread.start()
            try:
                deadline = time.monotonic() + 10
                while not server.started:
                    self.assertTrue(thread.is_alive() and time.monotonic() < deadline)
                    time.sleep(0.01)
                port = listener.getsockname()[1]

                def call(method, path, payload=None):
                    connection = http.client.HTTPConnection("127.0.0.1", port, timeout=5)
                    try:
                        connection.request(method, path, body=json.dumps(payload) if payload else None,
                                           headers={"Content-Type": "application/json"})
                        response = connection.getresponse()
                        return response.status, json.loads(response.read())
                    finally:
                        connection.close()

                def poll(job_id, status):
                    deadline = time.monotonic() + 5
                    while True:
                        code, job = call("GET", "/jobs/" + job_id)
                        self.assertEqual(code, 200)
                        if job["status"] == status:
                            return job
                        self.assertLess(time.monotonic(), deadline)
                        time.sleep(0.01)

                for path in ("/jobs/missing", "/internal/document-index/jobs/missing"):
                    self.assertEqual(call("GET", path), (404, {"detail": "INDEX_JOB_NOT_FOUND"}))
                code, first = call("POST", "/index", PAYLOAD)
                self.assertEqual(code, 202)
                poll(first["jobId"], "FAILED")
                code, second = call("POST", "/internal/document-index/jobs", PAYLOAD)
                self.assertEqual(code, 202)
                self.assertNotEqual(first["jobId"], second["jobId"])
                self.assertEqual(poll(second["jobId"], "READY")["indexVersionId"], "17")
                self.assertEqual(call("GET", "/internal/document-index/jobs/" + first["jobId"])[1]["status"], "FAILED")
                self.assertEqual(call("POST", "/index", PAYLOAD), (202, {"jobId": second["jobId"]}))
                self.assertEqual(indexer.call_count, 2)
            finally:
                server.should_exit = True
                thread.join(timeout=10)
                self.assertFalse(thread.is_alive())


if __name__ == "__main__":
    unittest.main(verbosity=2)
