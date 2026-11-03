"""Unfiltered offline retrieval baseline; never returns registered answers."""
import math
import re
from collections import Counter

from .audit import normalize


# Experimental patterns, not a complete PII detector. Inspect BEFORE retrieval.
PATTERNS = (
    re.compile(r"(?<!\d)\d{6}\s*-\s*\d{7}(?!\d)"),
    re.compile(r"(?<!\d)01[016789][ -]?\d{3,4}[ -]?\d{4}(?!\d)"),
    re.compile(r"계좌.{0,16}?\d{2,6}\s*-\s*\d{2,6}\s*-\s*\d{2,8}"),
)


def privacy_warning(question):
    return any(pattern.search(question) for pattern in PATTERNS)


def features(text):
    text = "".join(c for c in normalize(text) if c.isalnum())
    return Counter(text[i:i+2] for i in range(len(text)-1))


def cosine(left, right):
    denominator = math.sqrt(sum(v*v for v in left.values()) * sum(v*v for v in right.values()))
    return sum(v * right.get(k, 0) for k, v in left.items()) / denominator if denominator else 0.0


def rank(question, index):
    vector = features(question)
    best = {}
    for intent, example in index:
        best[intent] = max(best.get(intent, 0.0), cosine(vector, example))
    return [{"intent_key": intent, "score": round(score, 6)}
            for intent, score in sorted(best.items(), key=lambda pair: (-pair[1], pair[0]))[:3]
            if score > 0]


def evaluate(tables):
    # Index is exclusively built from examples; eval labels are only used for scoring.
    index = [(row["intent_key"], features(row["example"])) for row in tables["examples"]]
    return evaluate_ranker(tables, lambda question: rank(question, index))


def evaluate_ranker(tables, ranker):
    """Common privacy gate and full-denominator scoring for offline rankers."""
    intents = {row["intent_key"] for row in tables["intents"]}
    results = []
    groups = {"ordinary": {"total": 0, "top3_hits": 0, "errors": 0},
              "no_answer": {"total": 0, "correct": 0, "errors": 0},
              "privacy": {"total": 0, "correct": 0, "errors": 0}}
    for index_number, row in enumerate(tables["eval"], 1):
        expected = row["expected_intent"]
        group = ("ordinary" if expected in intents else
                 "no_answer" if expected == "답 없음" else "privacy")
        counts = groups[group]
        counts["total"] += 1
        result = {"case_id": f"E{index_number:03}", "source_csv_row": index_number + 1,
                  "expected": expected}
        try:
            if privacy_warning(row["question"]):
                result.update(status="PRIVACY_WARNING", candidates=[])
            else:
                candidates = ranker(row["question"])
                result.update(status="CANDIDATES" if candidates else "NO_MATCH", candidates=candidates)
            if group == "ordinary":
                hit = expected in [candidate["intent_key"] for candidate in result["candidates"]]
                counts["top3_hits"] += int(hit)
            else:
                hit = result["status"] == ("NO_MATCH" if group == "no_answer" else "PRIVACY_WARNING")
                counts["correct"] += int(hit)
            result["correct_for_group_metric"] = hit
        except Exception as error:
            # Keep failed rows in the denominator. Never persist exception message/input.
            counts["errors"] += 1
            result.update(status="ERROR", error_type=type(error).__name__, candidates=[],
                          correct_for_group_metric=False)
        results.append(result)
    ordinary = groups["ordinary"]
    ordinary["top3_rate"] = ordinary["top3_hits"] / ordinary["total"] if ordinary["total"] else None
    metrics = {"scope": "OFFLINE_UNFILTERED_RETRIEVAL_DIAGNOSTIC",
               "method": "character_bigram_count_cosine_max_per_intent_v1",
               "indexed_rows": len(tables["examples"]), "evaluated_rows": len(results), "groups": groups,
               "policy": "positive similarity => candidates; zero => no match; no direct answers",
               "limitations": ["No authentication/business filtering; evaluation only",
                               "No calibrated no-answer threshold; supplied 0.6 not reused",
                               "Experimental PII patterns, not complete protection",
                               "No semantic embeddings/PDF retrieval/answer validation"]}
    return results, metrics
