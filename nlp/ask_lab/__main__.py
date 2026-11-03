import argparse
import json
import platform
import sys
from datetime import datetime, timezone
from pathlib import Path

from .audit import audit
from .baseline import evaluate


def main():
    parser = argparse.ArgumentParser(description="Read-only dummy-pack diagnostics")
    parser.add_argument("command", choices=["audit", "baseline", "fetch-model", "embedding", "calibrate", "validate-gate"])
    parser.add_argument("--pack", type=Path)
    parser.add_argument("--cache", type=Path, default=Path(".model_cache"))
    parser.add_argument("--threads", type=int, default=4)
    parser.add_argument("--device", choices=["cpu", "cuda"], default="cpu")
    parser.add_argument("--dataset", type=Path)
    parser.add_argument("--selection", type=Path)
    parser.add_argument("--output", type=Path,
                        help="New directory; existing results are never overwritten")
    args = parser.parse_args()
    if args.command == "fetch-model":
        from .embedding import fetch_model
        print(fetch_model(args.cache))
        return 0
    if args.pack is None or args.output is None:
        parser.error("--pack and --output are required for diagnostics")
    if args.threads < 1:
        parser.error("--threads must be positive")
    if args.command in ("calibrate", "validate-gate"):
        from .calibration import run
        return run(args)
    if args.output.resolve().is_relative_to(args.pack.resolve()):
        parser.error("Output must be outside the read-only source pack")
    report, tables = audit(args.pack)
    report["runtime"] = {"python": sys.version, "platform": platform.platform()}
    report["created_at_utc"] = datetime.now(timezone.utc).isoformat()
    args.output.mkdir(parents=True, exist_ok=False)
    (args.output / "audit.json").write_text(
        json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    if report["errors"]:
        print(f"Validation failed: {len(report['errors'])} errors; see audit.json")
        return 1
    if args.command in ("baseline", "embedding"):
        if args.command == "embedding":
            from .embedding import evaluate_embedding
            results, metrics = evaluate_embedding(tables, args.cache, args.threads, args.device)
        else:
            results, metrics = evaluate(tables)
        (args.output / "predictions.json").write_text(
            json.dumps(results, ensure_ascii=False, indent=2), encoding="utf-8")
        (args.output / "metrics.json").write_text(
            json.dumps(metrics, ensure_ascii=False, indent=2), encoding="utf-8")
        print(json.dumps(metrics, ensure_ascii=False))
        return int(any(group["errors"] for group in metrics["groups"].values()))
    else:
        print(json.dumps({"counts": report["counts"], "warnings": report["warnings"]},
                         ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
