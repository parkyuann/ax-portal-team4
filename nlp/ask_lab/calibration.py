"""Offline candidate/no-evidence experiment; calibration and validation are separate runs."""
import csv
import json
import math
import platform
import sys
from collections import Counter
from datetime import datetime, timezone
from fractions import Fraction
from pathlib import Path

from .audit import audit, digest
from .baseline import privacy_warning
from .embedding import load_ranker, record_timings


CONTRACT = {
    "version": "candidate_gate_v1",
    "gate": "CANDIDATES iff nonempty top3 and rounded top1 cosine >= threshold; else NO_EVIDENCE",
    "score_precision_decimals": 6,
    "threshold_grid": "0..1 inclusive step 0.001, plus 1.000001 (reject all)",
    "objective": "maximize (supported_candidate_retention + no_evidence_recall) / 2",
    "tie_breaks": ["fewer unsupported acceptances", "fewer supported rejections", "lower threshold"],
    "eligible": "threshold_eligible=YES only; other cases remain POLICY_NOT_IMPLEMENTED",
    "success_claim": "report improvement vs threshold 0 and both error rates; no official acceptance target",
    "direct_answer": "disabled",
    "stop": "no selection on inference error/privacy block; no tuning after validation",
    "validation_prior_exposure": "structure and some content previously inspected; not unseen final test",
}
GRID = [i / 1000 for i in range(1001)] + [1.000001]


def write_json(path, value):
    with Path(path).open("x", encoding="utf-8") as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)


def read_split(path, split, intent_keys):
    with Path(path).open(encoding="utf-8-sig", newline="") as stream:
        reader = csv.DictReader(stream, strict=True)
        required = {"case_id", "split", "question", "expected_gate", "acceptable_intents",
                    "threshold_eligible", "decision_layer", "label_status"}
        if not required <= set(reader.fieldnames or []):
            raise ValueError("Missing dataset columns")
        rows = list(reader)
    seen = set()
    for row in rows:
        if (None in row or any(v is None for v in row.values()) or not row["case_id"]
                or row["case_id"] in seen or row["split"] != split or not row["question"].strip()
                or row["label_status"] != "USER_APPROVED_GOLD"
                or row["threshold_eligible"] not in ("YES", "NO")
                or row["expected_gate"] not in ("CANDIDATES", "NO_EVIDENCE", "REVIEW_REQUIRED")):
            raise ValueError("Invalid dataset row")
        seen.add(row["case_id"])
        acceptable = set(filter(None, row["acceptable_intents"].split(";")))
        if acceptable - intent_keys:
            raise ValueError("Unknown acceptable intent")
        if row["threshold_eligible"] == "YES":
            if row["expected_gate"] == "REVIEW_REQUIRED":
                raise ValueError("Nonbinary threshold label")
            if row["expected_gate"] == "CANDIDATES" and not acceptable:
                raise ValueError("Candidate label has no acceptable intent")
    if not rows:
        raise ValueError("Empty dataset")
    return rows


def score_rows(rows, ranker):
    results = []
    for row in rows:
        result = {key: row[key] for key in ("case_id", "split", "expected_gate",
                  "threshold_eligible", "decision_layer")}
        result["acceptable_intents"] = list(filter(None, row["acceptable_intents"].split(";")))
        result.update(candidates=[], top1_score=None)
        if row["threshold_eligible"] == "NO":
            result["status"] = "POLICY_NOT_IMPLEMENTED"
        elif privacy_warning(row["question"]):
            result["status"] = "PRIVACY_WARNING"
        else:
            try:
                candidates = ranker(row["question"])
                score = candidates[0]["score"] if candidates else 0.0
                if not math.isfinite(score):
                    raise ValueError("Invalid score")
                result.update(status="SCORED", candidates=candidates, top1_score=score)
            except Exception as error:
                result.update(status="ERROR", error_type=type(error).__name__)
        results.append(result)
    return results


def gate(row, threshold):
    if row["status"] != "SCORED":
        return row["status"]
    return "CANDIDATES" if row["candidates"] and row["top1_score"] >= threshold else "NO_EVIDENCE"


def summarize(rows, threshold):
    eligible = [r for r in rows if r["threshold_eligible"] == "YES"]
    supported = [r for r in eligible if r["expected_gate"] == "CANDIDATES"]
    unsupported = [r for r in eligible if r["expected_gate"] == "NO_EVIDENCE"]
    retained = sum(gate(r, threshold) == "CANDIDATES" for r in supported)
    rejected = sum(gate(r, threshold) == "NO_EVIDENCE" for r in supported)
    no_evidence = sum(gate(r, threshold) == "NO_EVIDENCE" for r in unsupported)
    accepted = sum(gate(r, threshold) == "CANDIDATES" for r in unsupported)
    top3 = lambda r: bool(set(r["acceptable_intents"]) & {c["intent_key"] for c in r["candidates"]})
    ratio = lambda a, b: a / b if b else None
    retention = ratio(retained, len(supported))
    recall = ratio(no_evidence, len(unsupported))
    return {
        "threshold": threshold, "total_rows": len(rows), "eligible_total": len(eligible),
        "supported_total": len(supported), "unsupported_total": len(unsupported),
        "supported_retained": retained, "supported_rejected": rejected,
        "unsupported_rejected": no_evidence, "unsupported_accepted": accepted,
        "supported_retention_rate": retention, "supported_false_rejection_rate": ratio(rejected, len(supported)),
        "no_evidence_recall": recall, "unsupported_false_acceptance_rate": ratio(accepted, len(unsupported)),
        "balanced_gate_accuracy": (retention + recall) / 2 if retention is not None and recall is not None else None,
        "supported_top3_hits_before_gate": sum(top3(r) for r in supported),
        "supported_top3_hits_after_gate": sum(gate(r, threshold) == "CANDIDATES" and top3(r) for r in supported),
        "gate_and_intent_correct": no_evidence + sum(gate(r, threshold) == "CANDIDATES" and top3(r) for r in supported),
        "outcome_errors_or_privacy_blocks": sum(r["status"] != "SCORED" for r in eligible),
        "inference_errors": sum(r["status"] == "ERROR" for r in eligible),
        "policy_not_implemented": len(rows) - len(eligible),
        "policy_layers": dict(Counter(r["decision_layer"] for r in rows if r["threshold_eligible"] == "NO")),
        "direct_answers": 0, "direct_answer_accuracy": None,
    }


def select_threshold(rows):
    sweep = [summarize(rows, t) for t in GRID]
    if sweep[0]["outcome_errors_or_privacy_blocks"]:
        raise ValueError("Cannot select on failed inference")
    if not sweep[0]["supported_total"] or not sweep[0]["unsupported_total"]:
        raise ValueError("Both label groups required")
    def key(m):
        objective = (Fraction(m["supported_retained"], m["supported_total"])
                     + Fraction(m["unsupported_rejected"], m["unsupported_total"])) / 2
        return (-objective, m["unsupported_accepted"], m["supported_rejected"], m["threshold"])
    return min(sweep, key=key), sweep


def model_signature(metadata):
    return {k: metadata.get(k) for k in ("model_id", "revision", "model_files_sha256", "packages",
            "device", "model_device", "threads", "prefix_examples", "prefix_question",
            "normalize_embeddings", "max_seq_length")}


def run(args):
    split = "calibration" if args.command == "calibrate" else "validation"
    if args.dataset is None or (split == "validation" and args.selection is None):
        raise ValueError("Dataset and frozen selection required")
    for source in (args.pack, args.dataset.parent, args.cache):
        if args.output.resolve().is_relative_to(source.resolve()):
            raise ValueError("Output must be outside input directories")
    args.output.mkdir(parents=True, exist_ok=False)
    write_json(args.output / "contract.json", CONTRACT)
    try:
        report, tables = audit(args.pack)
        write_json(args.output / "audit.json", report)
        if report["errors"]:
            raise ValueError("Pack audit failed")
        verification_path = args.dataset.parent / "verification.json"
        gold = json.loads(verification_path.read_text(encoding="utf-8"))
        for name, value in gold["final_artifacts_sha256"].items():
            path = (args.dataset.parent / name).resolve()
            if not path.is_relative_to(args.dataset.parent.resolve()) or digest(path) != value:
                raise ValueError("Goldset content changed")
        if args.dataset.name not in gold["final_artifacts_sha256"]:
            raise ValueError("Dataset not bound to gold verification")
        rows = read_split(args.dataset, split, {r["intent_key"] for r in tables["intents"]})
        sources = {str(args.dataset.resolve()): digest(args.dataset),
                   str(verification_path.resolve()): digest(verification_path)}
        frozen = None
        if split == "validation":
            frozen = json.loads(args.selection.read_text(encoding="utf-8"))
            if frozen["contract"] != CONTRACT or frozen["code_manifest"] != report["code_manifest"]:
                raise ValueError("Contract or code changed after selection")
            if frozen["pack_manifest"] != report["manifest"]:
                raise ValueError("Index/input changed after selection")
            if any(digest(Path(path)) != value for path, value in frozen["bound_files_sha256"].items()):
                raise ValueError("Calibration artifacts changed after selection")
            if {r["case_id"] for r in rows} & set(frozen["calibration_case_ids"]):
                raise ValueError("Calibration/validation case overlap")
            sources[str(args.selection.resolve())] = digest(args.selection)
        write_json(args.output / "inputs.json", {"split": split, "files_sha256": sources,
                   "runtime": {"python": sys.version, "platform": platform.platform()},
                   "created_at_utc": datetime.now(timezone.utc).isoformat()})
        ranker, metadata = load_ranker(tables["examples"], args.cache, args.threads, args.device)
        if frozen is not None and model_signature(metadata) != frozen["model_signature"]:
            raise ValueError("Model/runtime changed after selection")
        scores = score_rows(rows, ranker)
        record_timings(ranker, metadata)
        write_json(args.output / "model.json", metadata)
        write_json(args.output / "raw_predictions.json", scores)
        baseline = summarize(scores, 0)
        if metadata["load_status"] != "READY" or baseline["outcome_errors_or_privacy_blocks"]:
            write_json(args.output / "metrics.json", {"baseline": baseline, "status": "FAILED_NO_SELECTION"})
            return 1
        if split == "calibration":
            selected, sweep = select_threshold(scores)
            write_json(args.output / "threshold_sweep.json", sweep)
            threshold = selected["threshold"]
            bound = {**sources, **{str((args.output / name).resolve()): digest(args.output / name)
                     for name in ("contract.json", "raw_predictions.json", "threshold_sweep.json", "model.json")}}
            selection = {"contract": CONTRACT, "threshold": threshold, "selected_metrics": selected,
                "selected_at_utc": datetime.now(timezone.utc).isoformat(),
                "selection_data": "calibration only; validation not scored or read by selection",
                "model_signature": model_signature(metadata), "pack_manifest": report["manifest"],
                "code_manifest": report["code_manifest"], "bound_files_sha256": bound,
                "calibration_case_ids": [r["case_id"] for r in rows]}
            write_json(args.output / "selection.json", selection)
        else:
            threshold = frozen["threshold"]
        predictions = [{**row, "actual_gate": gate(row, threshold)} for row in scores]
        write_json(args.output / "predictions.json", predictions)
        metrics = {"split": split, "baseline": baseline, "selected": summarize(scores, threshold),
                   "status": "OFFLINE_EXPERIMENT_ONLY", "runtime_policy_updated": False}
        write_json(args.output / "metrics.json", metrics)
        print(json.dumps(metrics, ensure_ascii=False))
        return 0
    except Exception as error:
        write_json(args.output / "failure.json", {"error_type": type(error).__name__,
                   "status": "STOPPED_NO_FALLBACK", "split": split})
        print("Experiment stopped; see failure.json")
        return 1
