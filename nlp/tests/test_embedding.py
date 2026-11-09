import json
import sys
import types
import unittest
from unittest.mock import patch

from ask_lab.baseline import evaluate_ranker
from ask_lab.embedding import E5Ranker, aggregate_scores, evaluate_embedding


class Matrix:
    def __matmul__(self, vector):
        return [.9, .8, .7, .6]


class Encoder:
    def __init__(self):
        self.calls = []

    def encode(self, texts, **kwargs):
        self.calls.append((texts, kwargs))
        return Matrix() if len(self.calls) == 1 else [[1., 0.]]


class EmbeddingTests(unittest.TestCase):
    def test_cuda_unavailable_is_error_not_cpu_fallback(self):
        torch = types.SimpleNamespace(set_num_threads=lambda _: None, manual_seed=lambda _: None,
                                      cuda=types.SimpleNamespace(is_available=lambda: False))
        transformer = types.SimpleNamespace(SentenceTransformer=lambda *a, **k: self.fail("model loaded"))
        tables = {"intents": [{"intent_key": "a"}], "examples": [],
                  "eval": [{"question": "질문", "expected_intent": "a"}]}
        with patch.dict(sys.modules, {"torch": torch, "sentence_transformers": transformer}), \
             patch("ask_lab.embedding.version", return_value="test"):
            rows, metrics = evaluate_embedding(tables, "missing", device="cuda")
        self.assertEqual(rows[0]["status"], "ERROR")
        self.assertEqual(metrics["embedding"]["device"], "cuda")
        self.assertEqual(metrics["embedding"]["load_status"], "ERROR")
    def test_symmetric_prefix_normalization_and_examples_only_index(self):
        encoder = Encoder()
        examples = [{"intent_key": key, "example": text}
                    for key, text in zip(["a", "a", "b", "c"], ["연차", "휴가", "출장", "경비"])]
        ranker = E5Ranker(examples, encoder)
        result = ranker("검증 질문")
        self.assertEqual(encoder.calls[0][0], ["query: 연차", "query: 휴가", "query: 출장", "query: 경비"])
        self.assertEqual(encoder.calls[1][0], ["query: 검증 질문"])
        self.assertTrue(all(kwargs["normalize_embeddings"] for _, kwargs in encoder.calls))
        self.assertEqual([r["intent_key"] for r in result], ["a", "b", "c"])

    def test_invalid_vectors_fail_instead_of_becoming_candidates(self):
        for scores in ([float("nan")], [float("inf")], []):
            with self.assertRaises(ValueError):
                aggregate_scores(["a"], scores)

    def test_embedding_privacy_gate_and_error_denominator(self):
        number = "900101-1234567"
        tables = {"intents": [{"intent_key": "a"}], "examples": [],
                  "eval": [{"question": number, "expected_intent": "개인정보 경고"},
                           {"question": "질문", "expected_intent": "a"},
                           {"question": "미지원", "expected_intent": "답 없음"}]}
        with patch("ask_lab.embedding.E5Ranker.__call__", side_effect=RuntimeError("private")) as call:
            results, metrics = evaluate_ranker(tables, lambda q: E5Ranker.__call__(None, q))
        self.assertEqual(call.call_count, 2)
        self.assertEqual([r["status"] for r in results], ["PRIVACY_WARNING", "ERROR", "ERROR"])
        self.assertEqual(metrics["groups"]["ordinary"]["errors"], 1)
        self.assertEqual(metrics["groups"]["no_answer"]["errors"], 1)
        self.assertNotIn(number, json.dumps(results))
        self.assertNotIn("private", json.dumps(results))


if __name__ == "__main__":
    unittest.main()
