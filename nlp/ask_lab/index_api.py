"""Local internal HTTP adapter for accepting and polling document index jobs."""

import os
from concurrent.futures import ThreadPoolExecutor
from contextlib import asynccontextmanager
from threading import Lock
from uuid import uuid4

import psycopg
from fastapi import FastAPI, HTTPException
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from .index_job import IndexFailure, IndexRequest, PdfIndexer


class IndexJobs:
    def __init__(self, indexer, executor):
        self.indexer = indexer
        self.lock = Lock()
        # After restart Spring must request indexing again; V3 reuses a matching completed index.
        self.requests = {}
        self.jobs = {}
        self.executor = executor

    def accept(self, request):
        key = (request.document_id, request.file_version)
        with self.lock:
            if key in self.requests:
                previous, job_id = self.requests[key]
                if previous != request:
                    raise HTTPException(409, detail="INDEX_REQUEST_CONFLICT")
                # Only a confirmed failure starts a new attempt; retain old jobs for polling.
                if self.jobs[job_id]["status"] != "FAILED":
                    return self.jobs[job_id].copy()

            job_id = uuid4().hex
            job = {
                "jobId": job_id,
                "documentId": request.document_id,
                "fileVersion": request.file_version,
                "fileHash": request.file_hash,
                "status": "QUEUED",
            }
            self.requests[key] = (request, job_id)
            self.jobs[job_id] = job
            self.executor.submit(self.run, request, job_id)
            return job.copy()

    def poll(self, job_id):
        with self.lock:
            if job_id not in self.jobs:
                raise HTTPException(404, detail="INDEX_JOB_NOT_FOUND")
            return self.jobs[job_id].copy()

    def run(self, request, job_id):
        with self.lock:
            self.jobs[job_id]["status"] = "PROCESSING"
        try:
            result = self.indexer(request)
        except IndexFailure as error:
            result = {"status": "FAILED", "errorCode": str(error)}
        except psycopg.Error:
            result = {"status": "FAILED", "errorCode": "INDEX_STORAGE_FAILED"}
        except Exception:
            result = {"status": "FAILED", "errorCode": "INDEX_FAILED"}
        if "errorCode" in result:
            result["message"] = result["errorCode"]
        with self.lock:
            self.jobs[job_id].update(result)


def create_app(indexer, searcher=None):
    @asynccontextmanager
    async def lifespan(app):
        with ThreadPoolExecutor(max_workers=1, thread_name_prefix="pdf-index") as executor:
            app.state.jobs = IndexJobs(indexer, executor)
            yield

    app = FastAPI(lifespan=lifespan, docs_url=None, redoc_url=None, openapi_url=None)

    @app.exception_handler(RequestValidationError)
    async def invalid_request(_request, _error):
        return JSONResponse(status_code=422, content={"detail": "INVALID_INDEX_REQUEST"})

    from .ask_search_api import SearchRequest, PrepareRequest

    @app.post("/internal/ask/prepare")
    def prepare(request: PrepareRequest):
        if searcher is None:
            raise HTTPException(503, detail="SEARCH_UNAVAILABLE")
        try:
            return searcher.prepare(request)
        except Exception:
            raise HTTPException(503, detail="SEARCH_UNAVAILABLE") from None

    @app.post("/internal/ask/search")
    def search(request: SearchRequest):
        if searcher is None:
            raise HTTPException(503, detail="SEARCH_UNAVAILABLE")
        try:
            return searcher(request)
        except HTTPException:
            raise
        except Exception:
            # Do not log or expose question, DB URL, paths or exception details.
            raise HTTPException(503, detail="SEARCH_UNAVAILABLE") from None

    @app.post("/internal/document-index/jobs", status_code=202)
    def accept(request: IndexRequest):
        return app.state.jobs.accept(request)

    @app.post("/index", status_code=202)
    def accept_from_portal(request: IndexRequest):
        return {"jobId": app.state.jobs.accept(request)["jobId"]}

    @app.get("/jobs/{job_id}")
    @app.get("/internal/document-index/jobs/{job_id}")
    def poll(job_id: str):
        return app.state.jobs.poll(job_id)

    return app


def app_from_env():
    indexer = PdfIndexer(
        os.environ["NLP_UPLOAD_ROOT"],
        os.environ["NLP_MODEL_CACHE"],
        os.environ["NLP_INDEX_DATABASE_URL"],
    )
    from .ask_search_api import AskSearch
    # 모델이 준비되기 전 포트를 열지 않는다. 첫 관리 등록이 차가운 모델 로딩으로 시간 초과하지 않게 한다.
    _encoder = indexer.encoder
    flag = os.environ.get("NLP_SUPPLIES_EXPANSION_ENABLED", "false").lower()
    if flag not in ("true", "false"):
        raise ValueError("Invalid NLP_SUPPLIES_EXPANSION_ENABLED")
    return create_app(indexer, AskSearch(indexer, supplies_expansion_enabled=flag == "true"))
