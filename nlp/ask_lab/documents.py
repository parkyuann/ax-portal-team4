"""Offline, versioned PDF passage retrieval. No authentication or factual answers.

Run extraction with pypdf; build/search with the existing pinned E5 environment.
"""
import argparse
import csv
import hashlib
import json
import math
import os
import platform
import re
import sys
from collections import Counter
from datetime import datetime, timezone
from importlib.metadata import version
from pathlib import Path
from time import perf_counter

from .audit import digest
from .baseline import cosine, features, privacy_warning
from .embedding import MODEL_ID, REVISION, model_path


def read_json(path):
    return json.loads(Path(path).read_text(encoding="utf-8"))


def write_json(path, value):
    Path(path).write_text(json.dumps(value, ensure_ascii=False, indent=2), encoding="utf-8")


def rows(path):
    with Path(path).open(encoding="utf-8-sig", newline="") as stream:
        return list(csv.DictReader(stream))


def new_output(output, *sources):
    output = Path(output).resolve()
    for source in sources:
        if output.is_relative_to(Path(source).resolve()):
            raise ValueError("Output must be outside source directories")
    output.mkdir(parents=True, exist_ok=False)
    return output


def provenance():
    return {"created_at_utc": datetime.now(timezone.utc).isoformat(),
            "python": sys.version, "platform": platform.platform(),
            "code_sha256": {p.name: digest(p) for p in sorted(Path(__file__).parent.glob("*.py"))}}


def extract(pack, output, render=False):
    from pypdf import PdfReader
    output = new_output(output, pack)
    folder = Path(pack).resolve() / "08_문서"
    catalog = rows(folder / "documents.csv")
    if len({r["title"] for r in catalog}) != len(catalog):
        raise ValueError("Duplicate document title")
    pages, documents, errors = [], [], []
    for number, row in enumerate(catalog, 1):
        # Frozen sidecar IDs, matching the existing D01-D04 review. CSV untouched.
        doc = {"doc_id": f"D{number:02}", "document_title": row["title"],
               "business_raw": row["business"], "file": row["file"]}
        if not row["file"]:
            documents.append({**doc, "status": "EXTERNAL_NOT_FETCHED"})
            continue
        path = (folder / row["file"]).resolve()
        if not path.is_relative_to(folder) or path.suffix.lower() != ".pdf":
            errors.append({"doc_id": doc["doc_id"], "error_type": "InvalidPath"})
            documents.append({**doc, "status": "EXTRACTION_FAILED"})
            continue
        try:
            doc["pdf_sha256"] = digest(path)
            doc["document_version"] = doc["pdf_sha256"]
            reader = PdfReader(path, strict=True)
            doc["page_count"] = len(reader.pages)
            doc["status"] = "EXTRACTED"
            renderer = None
            if render:
                import pypdfium2
                renderer = pypdfium2.PdfDocument(str(path))
            for page_no, page in enumerate(reader.pages, 1):
                entry = {**doc, "page": page_no, "visual_status": "NOT_REVIEWED"}
                try:
                    text = page.extract_text() or ""
                    entry.update(text=text, text_sha256=hashlib.sha256(text.encode()).hexdigest(),
                                 extraction_status="TEXT_EXTRACTED" if text.strip() else "NO_EXTRACTED_TEXT")
                except Exception as error:
                    entry.update(text="", extraction_status="EXTRACTION_FAILED", error_type=type(error).__name__)
                    errors.append({"doc_id": doc["doc_id"], "page": page_no, "error_type": type(error).__name__})
                if renderer is not None:
                    try:
                        image_path = output / f"{doc['doc_id']}-p{page_no}.png"
                        bitmap = renderer[page_no - 1].render(scale=1.2)
                        bitmap.to_pil().save(image_path)
                        bitmap.close()
                        entry["render_file"] = image_path.name
                        entry["render_sha256"] = digest(image_path)
                    except Exception as error:
                        entry["render_error_type"] = type(error).__name__
                        errors.append({"doc_id": doc["doc_id"], "page": page_no,
                                       "stage": "RENDER", "error_type": type(error).__name__})
                pages.append(entry)
            if renderer is not None:
                renderer.close()
            documents.append(doc)
        except Exception as error:
            documents.append({**doc, "status": "EXTRACTION_FAILED", "error_type": type(error).__name__})
            errors.append({"doc_id": doc["doc_id"], "error_type": type(error).__name__})
    write_json(output / "pages.json", pages)
    write_json(output / "extraction.json", {**provenance(), "documents": documents, "errors": errors,
               "catalog_sha256": digest(folder / "documents.csv"), "extractor": {"pypdf": version("pypdf")},
               "renderer": {"pypdfium2": version("pypdfium2")} if render else None,
               "page_status_counts": dict(Counter(p["extraction_status"] for p in pages)),
               "pages_sha256": digest(output / "pages.json"),
               "blank_policy": "NO_EXTRACTED_TEXT does not mean blank; visual review required"})
    return int(bool(errors))


def load_encoder(cache, device, threads):
    os.environ.update(HF_HUB_OFFLINE="1", TRANSFORMERS_OFFLINE="1", HF_HUB_DISABLE_TELEMETRY="1")
    import torch
    from sentence_transformers import SentenceTransformer
    torch.set_num_threads(threads)
    torch.manual_seed(0)
    if device == "cuda" and not torch.cuda.is_available():
        raise RuntimeError("CUDA unavailable")
    snapshot = model_path(cache)
    if not snapshot.is_dir():
        raise FileNotFoundError("Pinned snapshot missing")
    encoder = SentenceTransformer(str(snapshot), device=device, local_files_only=True, trust_remote_code=False)
    encoder.max_seq_length = 512
    if encoder.device.type != device or encoder.get_embedding_dimension() != 384:
        raise ValueError("Unexpected device/dimension")
    metadata = {"model_id": MODEL_ID, "revision": REVISION, "device": str(encoder.device),
                "max_seq_length": 512, "dimension": 384, "normalize_embeddings": True,
                "question_prefix": "query: ", "passage_prefix": "passage: ",
                "model_files_sha256": {p.relative_to(snapshot).as_posix(): digest(p)
                                       for p in sorted(snapshot.rglob("*")) if p.is_file()},
                "packages": {p: version(p) for p in ("torch", "sentence-transformers", "transformers", "numpy")}}
    if device == "cuda":
        metadata["gpu_name"] = torch.cuda.get_device_name(0)
    return encoder, metadata


def split_page(page, tokenizer, limit=240):
    """Line/paragraph units, greedy packing; exact raw offsets, no cross-page merge.

    Strip only the two known header/footer lines. Oversize units split by character
    boundary with token recounting, so even an extremely long line is preserved.
    """
    text = page["text"]
    spans = [(m.start(), m.end()) for m in re.finditer(r"[^\n]+(?:\n|$)", text) if m.group().strip()]
    spans = [(a, b) for a, b in spans if not ("|  가상의 예시 문서" in text[a:b]
             or re.fullmatch(r"\s*\d+\s*쪽\s*", text[a:b]))]
    count = lambda s: len(tokenizer.encode("passage: " + s, truncation=False))
    units = []
    for start, end in spans:
        while start < end:
            if count(text[start:end]) <= limit:
                units.append((start, end))
                break
            low, high = start + 1, end
            while low < high:
                mid = (low + high + 1) // 2
                if count(text[start:mid]) <= limit:
                    low = mid
                else:
                    high = mid - 1
            if count(text[start:low]) > limit:
                raise ValueError("Token budget too small")
            units.append((start, low))
            start = low
    packed = []
    for start, end in units:
        if packed and start == packed[-1][1] and count(text[packed[-1][0]:end]) <= limit:
            packed[-1] = (packed[-1][0], end)
        else:
            packed.append((start, end))
    result = []
    for i, (start, end) in enumerate(packed, 1):
        result.append({k: page[k] for k in ("doc_id", "document_title", "document_version", "pdf_sha256",
                                          "business_raw", "page", "text_sha256")})
        result[-1].update(chunk_id=f"{page['doc_id']}:{page['document_version'][:12]}:p{page['page']}:c{i}",
                          start=start, end=end, text=text[start:end], token_count=count(text[start:end]))
    return result


def encode_pages(pages, encoder):
    chunks = [chunk for page in pages for chunk in split_page(page, encoder.tokenizer)]
    if not chunks or any(chunk["token_count"] > 512 for chunk in chunks):
        raise ValueError("Empty index or truncation")
    vectors = encoder.encode(["passage: " + chunk["text"] for chunk in chunks], normalize_embeddings=True,
                             convert_to_numpy=True, batch_size=16, show_progress_bar=False, prompt="")
    validate_vectors(vectors, len(chunks))
    return chunks, vectors


def build_index(extraction, output, cache, device, threads):
    import numpy as np
    output = new_output(output, extraction, cache)
    try:
        report = read_json(Path(extraction) / "extraction.json")
        if report["errors"] or digest(Path(extraction) / "pages.json") != report["pages_sha256"]:
            raise ValueError("Extraction failed or changed")
        pages = read_json(Path(extraction) / "pages.json")
        if any(p["extraction_status"] != "TEXT_EXTRACTED" for p in pages):
            raise ValueError("Non-text pages require explicit review before index publication")
        encoder, metadata = load_encoder(cache, device, threads)
        chunks, vectors = encode_pages(pages, encoder)
        write_json(output / "chunks.json", chunks)
        np.save(output / "vectors.npy", vectors, allow_pickle=False)
        write_json(output / "model.json", metadata)
        manifest = {**provenance(), "status": "READY", "scope": "OFFLINE_DOCUMENT_PASSAGES",
                    "extraction_sha256": digest(Path(extraction) / "extraction.json"),
                    "pages_sha256": report["pages_sha256"], "chunk_count": len(chunks),
                    "splitter": "line packing, exact offsets, page boundaries, max 240 prefixed tokens, no overlap",
                    "catalog": report["documents"], "files": {f: digest(output / f) for f in
                    ("chunks.json", "vectors.npy", "model.json")}, "truncated_passages": 0}
        write_json(output / "manifest.json", manifest)
        return 0
    except Exception as error:
        write_json(output / "failure.json", {**provenance(), "status": "INDEX_ERROR", "error_type": type(error).__name__})
        return 1


def validate_vectors(vectors, count):
    import numpy as np
    if vectors.shape != (count, 384) or not np.isfinite(vectors).all():
        raise ValueError("Invalid vector shape or nonfinite vector")
    if not np.allclose(np.linalg.norm(vectors, axis=1), 1, atol=1e-4):
        raise ValueError("Vectors not normalized")


class DocumentSearch:
    def __init__(self, index, cache, device="cpu", threads=4):
        import numpy as np
        self.path = Path(index)
        self.manifest = read_json(self.path / "manifest.json")
        if self.manifest["status"] != "READY":
            raise ValueError("Index not ready")
        for name, sha in self.manifest["files"].items():
            if name not in ("chunks.json", "vectors.npy", "model.json") or digest(self.path / name) != sha:
                raise ValueError("Index integrity mismatch")
        self.version = digest(self.path / "manifest.json")
        self.chunks = read_json(self.path / "chunks.json")
        self.vectors = np.load(self.path / "vectors.npy", allow_pickle=False)
        validate_vectors(self.vectors, len(self.chunks))
        self.encoder, current = load_encoder(cache, device, threads)
        saved = read_json(self.path / "model.json")
        for key in ("model_id", "revision", "model_files_sha256", "dimension", "max_seq_length",
                    "question_prefix", "passage_prefix", "normalize_embeddings"):
            if current[key] != saved[key]:
                raise ValueError("Model/index contract mismatch")
        self.runtime = current
        self.known_docs = {d["doc_id"] for d in self.manifest["catalog"] if d["status"] == "EXTRACTED"}
        self.lexical = [features(c["text"]) for c in self.chunks]

    def search(self, question, allowed_doc_ids, index_version, method="e5", top_k=3):
        # Before encoding AND before returning/logging anything derived from input.
        if privacy_warning(question):
            return {"status": "PRIVACY_WARNING", "results": []}
        if not question.strip() or not 1 <= top_k <= 10 or method not in ("e5", "keyword"):
            raise ValueError("Invalid search request")
        if index_version != self.version:
            raise ValueError("Stale scope/index version")
        if allowed_doc_ids is None:
            raise PermissionError("Server document scope required")
        allowed = set(allowed_doc_ids)
        if not allowed <= self.known_docs:
            raise PermissionError("Unknown document ID")
        if not allowed:
            return {"status": "ACCESS_DENIED", "results": []}
        eligible = [i for i, c in enumerate(self.chunks) if c["doc_id"] in allowed]
        if len(self.encoder.tokenizer.encode("query: " + question, truncation=False)) > 512:
            raise ValueError("Question token limit exceeded")
        start = perf_counter()
        if method == "e5":
            query = self.encoder.encode(["query: " + question], normalize_embeddings=True,
                                        convert_to_numpy=True, show_progress_bar=False, prompt="")
            validate_vectors(query, 1)
            scores = self.vectors[eligible] @ query[0]
        else:
            query = features(question)
            scores = [cosine(query, self.lexical[i]) for i in eligible]
        if not all(math.isfinite(float(s)) for s in scores):
            raise ValueError("Nonfinite score")
        ranked = sorted(zip(eligible, scores), key=lambda pair: (-float(pair[1]), self.chunks[pair[0]]["chunk_id"]))[:top_k]
        results = [{**self.chunks[i], "score": round(float(score), 6)} for i, score in ranked]
        return {"status": "RELATED_PASSAGES" if results else "NO_INDEXED_PASSAGES", "results": results,
                "elapsed_ms": (perf_counter() - start) * 1000,
                "meaning": "Related source text only; answer sufficiency and conditions not automatically verified"}


def evaluate(search, dataset, output):
    output = new_output(output, search.path, Path(dataset).parent)
    cases = rows(dataset)
    if not cases or len({c["case_id"] for c in cases}) != len(cases):
        raise ValueError("Empty or duplicate evaluation IDs")
    predictions, metrics = [], {}
    for method in ("keyword", "e5"):
        records = []
        for case in cases:
            record = {"case_id": case["case_id"], "method": method, "expected_policy": case["policy"],
                      "expected_doc": case["doc_id"], "expected_page": case["page"]}
            try:
                result = search.search(case["question"], search.known_docs, search.version, method)
                record.update(result)
                if case["policy"] == "SUPPORTED":
                    norm = lambda t: "".join(t.split())
                    matches = [r for r in result["results"] if r["doc_id"] == case["doc_id"]
                               and r["page"] == int(case["page"]) and norm(case["quote"]) in norm(r["text"])]
                    record["source_quote_top3_hit"] = bool(matches)
                    record["source_quote_top1_hit"] = bool(matches) and matches[0] == result["results"][0]
                else:
                    record["policy_validation"] = "NOT_IMPLEMENTED"
            except Exception as error:
                record.update(status="ERROR", error_type=type(error).__name__, results=[])
                if case["policy"] == "SUPPORTED":
                    record.update(source_quote_top3_hit=False, source_quote_top1_hit=False)
            records.append(record)
        supported = [r for r in records if r["expected_policy"] == "SUPPORTED"]
        metrics[method] = {"all_cases": len(records), "supported_denominator": len(supported),
                           "source_quote_top1_hits": sum(r.get("source_quote_top1_hit", False) for r in supported),
                           "source_quote_top3_hits": sum(r.get("source_quote_top3_hit", False) for r in supported),
                           "errors": sum(r["status"] == "ERROR" for r in records),
                           "policy_not_implemented": sum(r["expected_policy"] != "SUPPORTED" for r in records)}
        predictions.extend(records)
    write_json(output / "predictions.json", predictions)
    write_json(output / "metrics.json", {**provenance(), "methods": metrics, "index_version": search.version,
               "dataset_sha256": digest(Path(dataset)), "runtime": search.runtime,
               "scope": "Assistant-authored development source-quote retrieval checks; not unseen or human-approved",
               "limitations": ["No calibrated rejection or automatic condition/answer verification",
                               "No backend authentication, operational document viewer or content update integration",
                               "Unsupported/ambiguous cases retained, policy unimplemented; no accuracy claim",
                               "Local development device only; not operating Mac latency"]})
    return int(any(m["errors"] for m in metrics.values()))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=["extract", "index", "search", "evaluate"])
    parser.add_argument("--pack", type=Path, default=Path("Dummy_Pack"))
    parser.add_argument("--extraction", type=Path)
    parser.add_argument("--index", type=Path)
    parser.add_argument("--cache", type=Path, default=Path(".model_cache"))
    parser.add_argument("--device", choices=["cpu", "cuda"], default="cpu")
    parser.add_argument("--threads", type=int, default=4)
    parser.add_argument("--render", action="store_true")
    parser.add_argument("--dataset", type=Path)
    parser.add_argument("--question")
    parser.add_argument("--allowed-docs", help="Explicit offline fixture IDs, comma separated; not authentication")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if args.threads < 1:
        parser.error("threads must be positive")
    if args.command == "extract":
        return extract(args.pack, args.output, args.render)
    if args.command == "index":
        if args.extraction is None:
            parser.error("--extraction required")
        return build_index(args.extraction, args.output, args.cache, args.device, args.threads)
    if args.index is None:
        parser.error("--index required")
    if args.command == "evaluate" and args.dataset is None:
        parser.error("--dataset required")
    if args.command == "search" and (args.question is None or args.allowed_docs is None):
        parser.error("--question and --allowed-docs required")
    try:
        search = DocumentSearch(args.index, args.cache, args.device, args.threads)
    except Exception as error:
        # Setup failures also retain every evaluation row, including policy cases.
        output = new_output(args.output, args.index, args.pack, args.cache)
        failure = {**provenance(), "status": "ERROR", "error_type": type(error).__name__,
                   "stage": "SEARCH_SETUP", "results": []}
        if args.command == "evaluate":
            cases = rows(args.dataset)
            predictions = [{"case_id": c["case_id"], "method": method,
                            "expected_policy": c["policy"], "status": "ERROR", "results": [],
                            "error_type": type(error).__name__}
                           for method in ("keyword", "e5") for c in cases]
            write_json(output / "predictions.json", predictions)
            failure["methods"] = {m: {"all_cases": len(cases), "errors": len(cases),
                                       "supported_denominator": sum(c["policy"] == "SUPPORTED" for c in cases),
                                       "source_quote_top1_hits": 0, "source_quote_top3_hits": 0}
                                  for m in ("keyword", "e5")}
            write_json(output / "metrics.json", failure)
        else:
            write_json(output / "result.json", failure)
        return 1
    if args.command == "evaluate":
        return evaluate(search, args.dataset, args.output)
    output = new_output(args.output, args.index, args.pack, args.cache)
    try:
        result = search.search(args.question, args.allowed_docs.split(",") if args.allowed_docs else [], search.version)
    except Exception as error:
        result = {"status": "ERROR", "error_type": type(error).__name__, "results": []}
    write_json(output / "result.json", {**provenance(), **result, "index_version": search.version,
                                        "scope": "OFFLINE_FIXTURE_NOT_AUTHENTICATED"})
    return int(result["status"] == "ERROR")


if __name__ == "__main__":
    raise SystemExit(main())
