"""Pinned, local-only E5 intent diagnostic. No answers or operational permissions."""
import math
import os
import platform
import statistics
from importlib.metadata import version
from pathlib import Path
from time import perf_counter

from .audit import digest
from .baseline import evaluate_ranker

MODEL_ID = "intfloat/multilingual-e5-small"
REVISION = "614241f622f53c4eeff9890bdc4f31cfecc418b3"


def model_path(cache):
    return Path(cache) / ("models--" + MODEL_ID.replace("/", "--")) / "snapshots" / REVISION


def fetch_model(cache):
    """Explicit network setup only; evaluation never downloads files."""
    os.environ["HF_HUB_DISABLE_TELEMETRY"] = "1"
    from huggingface_hub import snapshot_download
    return snapshot_download(
        MODEL_ID, revision=REVISION, cache_dir=str(cache), token=False,
        allow_patterns=["*.json", "1_Pooling/config.json", "model.safetensors",
                        "sentencepiece.bpe.model", "README.md"],
        ignore_patterns=["onnx/*", "openvino/*", ".eval_results/*"],
    )


def aggregate_scores(intent_keys, scores):
    if len(intent_keys) != len(scores):
        raise ValueError("Invalid score count")
    best = {}
    for key, score in zip(intent_keys, scores):
        score = float(score)
        if not math.isfinite(score):
            raise ValueError("Nonfinite similarity")
        best[key] = max(best.get(key, -math.inf), score)
    return [{"intent_key": key, "score": round(score, 6)}
            for key, score in sorted(best.items(), key=lambda pair: (-pair[1], pair[0]))[:3]
            if score > 0]


class E5Ranker:
    def __init__(self, examples, encoder):
        self.encoder = encoder
        self.keys = [row["intent_key"] for row in examples]
        # Symmetric question/paraphrase matching: query prefix on BOTH sides.
        self.vectors = encoder.encode(
            ["query: " + row["example"] for row in examples],
            normalize_embeddings=True, batch_size=16, show_progress_bar=False,
            convert_to_numpy=True, prompt="",
        )
        self.timings_ms = []

    def __call__(self, question):
        start = perf_counter()
        try:
            vector = self.encoder.encode(
                ["query: " + question], normalize_embeddings=True,
                show_progress_bar=False, convert_to_numpy=True, prompt="",
            )[0]
            return aggregate_scores(self.keys, self.vectors @ vector)
        finally:
            self.timings_ms.append((perf_counter() - start) * 1000)


def load_ranker(examples, cache, threads=4, device="cpu"):
    os.environ["HF_HUB_OFFLINE"] = "1"
    os.environ["TRANSFORMERS_OFFLINE"] = "1"
    os.environ["HF_HUB_DISABLE_TELEMETRY"] = "1"
    metadata = {
        "model_id": MODEL_ID, "revision": REVISION, "device": device,
        "threads": threads, "prefix_examples": "query: ", "prefix_question": "query: ",
        "normalize_embeddings": True, "max_seq_length": 512,
        "expected_dimension": 384, "network_during_evaluation": False,
        "timing_scope": "development PC, one question encoding + intent ranking; no API/DB",
        "processor": platform.processor(), "load_status": "ERROR",
    }
    ranker = None
    start = perf_counter()
    try:
        import torch
        from sentence_transformers import SentenceTransformer
        for package in ("torch", "sentence-transformers", "transformers", "numpy", "huggingface-hub"):
            metadata.setdefault("packages", {})[package] = version(package)
        torch.set_num_threads(threads)
        torch.manual_seed(0)
        if device == "cuda":
            if not torch.cuda.is_available():
                raise RuntimeError("CUDA is unavailable")
            metadata["cuda_version"] = torch.version.cuda
            metadata["gpu_name"] = torch.cuda.get_device_name(0)
        snapshot = model_path(cache)
        if not snapshot.is_dir():
            raise FileNotFoundError("Pinned snapshot absent; run fetch-model first")
        metadata["model_files_sha256"] = {
            path.relative_to(snapshot).as_posix(): digest(path)
            for path in sorted(snapshot.rglob("*")) if path.is_file()
        }
        encoder = SentenceTransformer(str(snapshot), device=device, local_files_only=True,
                                      trust_remote_code=False)
        metadata["model_device"] = str(encoder.device)
        if encoder.device.type != device:
            raise RuntimeError("Model loaded on unexpected device")
        encoder.max_seq_length = 512
        if encoder.get_embedding_dimension() != 384:
            raise ValueError("Unexpected embedding dimension")
        metadata["load_ms"] = (perf_counter() - start) * 1000
        start = perf_counter()
        ranker = E5Ranker(examples, encoder)
        metadata["index_ms"] = (perf_counter() - start) * 1000
        metadata["load_status"] = "READY"
        metadata["truncation"] = {
            name: sum(len(encoder.tokenizer.encode("query: " + row[column],
                          truncation=False)) > 512 for row in rows)
            for name, rows, column in [("examples", examples, "example")]
        }
    except Exception as error:
        # No exception message: it could contain inputs or credential-bearing URLs.
        metadata["error_type"] = type(error).__name__
        metadata["load_status"] = "ERROR"
        def unavailable(question):
            raise RuntimeError("Embedding setup failed")
        ranker = unavailable
    return ranker, metadata


def record_timings(ranker, metadata):
    timings = getattr(ranker, "timings_ms", [])
    if timings:
        metadata["question_timing_ms"] = {
            "count": len(timings), "first": timings[0],
            "median": statistics.median(timings),
            "p95_nearest_rank": sorted(timings)[math.ceil(len(timings) * .95) - 1],
            "max": max(timings), "warmup_calls": 0,
            "includes_failed_calls": True,
        }


def evaluate_embedding(tables, cache, threads=4, device="cpu"):
    ranker, metadata = load_ranker(tables["examples"], cache, threads, device)
    results, metrics = evaluate_ranker(tables, ranker)
    metrics["method"] = "e5_small_query_query_cosine_max_per_intent_v1"
    metrics["limitations"] = [
        "Offline, no authentication/business filtering or registered answers",
        "Positive score => candidates; no calibrated no-answer threshold or direct answers",
        "Supplied 0.6 not reused; scores are not correctness probabilities",
        "Provided evaluation already inspected; not an unseen final test",
        "No PDF retrieval, answer/source validation, API or operating Mac measurement",
        "Experimental PII patterns, not complete protection",
    ]
    record_timings(ranker, metadata)
    metrics["embedding"] = metadata
    return results, metrics
