"""One-variable, read-only intent augmentation experiment; never publishes examples.

Uses an explicitly supplied, already-authored development set. Exact input overlap
checks cannot establish that semantic leakage is absent; human review remains pending.
"""
import argparse
import csv
import hashlib
import io
import json
import os
from collections import Counter
import urllib.request

import psycopg


def normalized(value):
    return "".join(value.lower().split())


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--development", required=True)
    parser.add_argument("--protected-evaluation", required=True)
    parser.add_argument("--business-id", type=int, required=True)
    args = parser.parse_args()
    with open(args.development, "rb") as stream:
        raw = stream.read()
    with open(args.protected_evaluation, "rb") as stream:
        protected_raw = stream.read()
    data = json.loads(raw)
    protected = list(csv.DictReader(io.StringIO(protected_raw.decode("utf-8-sig"))))
    with psycopg.connect(host=os.environ["PGHOST"], dbname=os.environ["PGDATABASE"],
                        user=os.environ["PGUSER"], password=os.environ["PGPASSWORD"],
                        options="-c default_transaction_read_only=on") as db:
        labels = {str(i): key.lower() for i, key in db.execute(
            "SELECT id,intent_key FROM intents WHERE business_id=%s AND active", (args.business_id,))}
        ids = {key: identifier for identifier, key in labels.items()}
        base = [{"intentId": str(i), "question": question} for i, question in db.execute("""
            SELECT i.id,e.question FROM intents i JOIN intent_examples e ON e.intent_id=i.id
            WHERE i.business_id=%s AND i.active AND e.active ORDER BY i.id,e.id
            """, (args.business_id,))]
        def current_version():
            return list(db.execute("""SELECT i.id,i.version,e.id,e.version,e.question,e.active
                FROM intents i JOIN intent_examples e ON e.intent_id=i.id
                WHERE i.business_id=%s ORDER BY i.id,e.id""", (args.business_id,)))
        before = current_version()
    development = data["development"]
    forbidden = {normalized(row["question"]) for row in protected + development + data["out_of_scope"]}
    forbidden.update(normalized(row["question"]) for row in base)
    extra = []
    for row in data["augmentation"]:
        if row["intent_key"] not in ids or normalized(row["example"]) in forbidden:
            raise ValueError("Unknown intent or exact overlap with protected/development/existing input")
        extra.append({"intentId": ids[row["intent_key"]], "question": row["example"]})
    if len({normalized(row["question"]) for row in extra}) != len(extra):
        raise ValueError("Duplicate augmentation examples")
    def search(question, examples):
        payload = {"businessId": str(args.business_id), "question": question,
                   "examples": examples, "allowedDocumentIds": []}
        request = urllib.request.Request("http://127.0.0.1:8000/internal/ask/search",
            json.dumps(payload).encode(), {"Content-Type": "application/json"})
        with urllib.request.urlopen(request, timeout=40) as response:
            return json.load(response)
    rows, versions = [], {}
    for variant, examples in (("before", base), ("after", base + extra)):
        for case in development + data["out_of_scope"]:
            result = search(case["question"], examples)
            pair = (result["modelVersion"], result["contentVersion"])
            if variant in versions and pair != versions[variant]:
                raise ValueError("Model/snapshot changed within variant")
            versions[variant] = pair
            predicted = [labels[row["intentId"]] for row in result["intents"]]
            expected = case.get("intent")
            rows.append({"variant": variant, "caseId": case["id"], "expected": expected,
                "predicted": predicted, "scores": [hit["score"] for hit in result["intents"]],
                "top1": bool(expected and predicted and predicted[0] == expected),
                "top3": bool(expected and expected in predicted), "empty": not predicted})
    if versions["before"][0] != versions["after"][0] or versions["before"][1] == versions["after"][1]:
        raise ValueError("Experiment must change only examples, keeping the model fixed")
    replay = search(development[0]["question"], base)
    if (replay["modelVersion"], replay["contentVersion"]) != versions["before"]:
        raise ValueError("Baseline cache did not recover after unpublished augmentation")
    with psycopg.connect(host=os.environ["PGHOST"], dbname=os.environ["PGDATABASE"],
                        user=os.environ["PGUSER"], password=os.environ["PGPASSWORD"],
                        options="-c default_transaction_read_only=on") as db:
        if current_version() != before:
            raise ValueError("Source DB changed during experiment")
    metrics = {}
    for variant in ("before", "after"):
        selected = [row for row in rows if row["variant"] == variant]
        supported = [row for row in selected if row["expected"] is not None]
        unsupported = [row for row in selected if row["expected"] is None]
        confusion = Counter((row["expected"], row["predicted"][0] if row["predicted"] else "EMPTY")
                            for row in supported if not row["top1"])
        metrics[variant] = {"ordinary": len(supported), "top1": sum(row["top1"] for row in supported),
            "top3": sum(row["top3"] for row in supported), "unsupported": len(unsupported),
            "unsupportedEmpty": sum(row["empty"] for row in unsupported),
            "confusionPairs": [{"expected": pair[0], "predicted": pair[1], "count": count}
                               for pair, count in confusion.most_common()]}
    print(json.dumps({"scope": "AI_AUTHORED_PREVIOUSLY_SEEN_INTENT_DIAGNOSTIC_NOT_ANSWER_GOLD",
        "developmentSha256": hashlib.sha256(raw).hexdigest(),
        "protectedEvaluationSha256": hashlib.sha256(protected_raw).hexdigest(),
        "baseExamples": len(base), "addedExamples": len(extra), "versions": versions,
        "metrics": metrics, "rows": rows, "sourceDatabaseUnchanged": True,
        "baselineSnapshotRecovered": True, "published": False,
        "decision": "Do not adopt without human review and independent validation; no model, threshold, Q&A, permission or DB example changes."}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
