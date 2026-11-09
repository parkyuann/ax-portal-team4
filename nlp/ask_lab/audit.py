"""Structural checks only; source truth and PDF contents are not validated."""
import csv
import hashlib
import json
from collections import Counter
from datetime import date
from pathlib import Path
from urllib.parse import urlsplit


SCHEMAS = {
    "intents": ("07_물어보기/intents.csv", "intent_key,name,business,target_type,target"),
    "examples": ("07_물어보기/intent_examples.csv", "intent_key,example"),
    "qa": ("07_물어보기/qa.csv", "qa_key,business,question,answer,source_doc,source_page"),
    "eval": ("07_물어보기/eval_questions.csv", "question,expected_intent"),
    "documents": ("08_문서/documents.csv", "title,doc_type,business,effective_date,file,url"),
    "businesses": ("01_목록/businesses.csv", "name,order,active"),
}


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def normalize(text):
    return "".join(text.lower().split())


def internal_path(value):
    return (value.startswith("/") and not value.startswith("//")
            and not any(c in value for c in ("\\", "?", "#", "%"))
            and all(part not in (".", "..") for part in value.split("/")))


def audit(pack):
    pack = pack.resolve()
    report = {"scope": "OFFLINE_STRUCTURE_ONLY", "pack": str(pack),
              "errors": [], "warnings": [], "counts": {}, "manifest": {},
              "code_manifest": {}}
    tables = {}

    def issue(level, code, table, row=None):
        report[level].append({"code": code, "table": table, "row": row})

    def record(path):
        report["manifest"][path.relative_to(pack).as_posix()] = digest(path)

    for path in sorted(Path(__file__).parent.glob("*.py")):
        report["code_manifest"][path.name] = digest(path)

    for name, (relative, schema) in SCHEMAS.items():
        path = pack / relative
        try:
            record(path)
            with path.open(encoding="utf-8-sig", newline="") as stream:
                reader = csv.DictReader(stream, strict=True)
                columns = schema.split(",")
                if (reader.fieldnames is None or len(reader.fieldnames) != len(columns)
                        or set(reader.fieldnames) != set(columns)):
                    issue("errors", "SCHEMA_MISMATCH", name)
                    tables[name] = []
                    continue
                rows = list(reader)
            if any(None in row or any(v is None for v in row.values()) for row in rows):
                issue("errors", "ROW_WIDTH_MISMATCH", name)
                rows = []
            tables[name] = rows
            report["counts"][name] = len(rows)
        except (OSError, UnicodeError, csv.Error):
            issue("errors", "UNREADABLE_INPUT", name)
            tables[name] = []

    settings = pack / "06_설정/settings.json"
    try:
        record(settings)
        config = json.loads(settings.read_text(encoding="utf-8-sig"))
        threshold = config["ask_confidence_threshold"]
        candidates = config["ask_candidates"]
        if type(threshold) not in (int, float) or not 0 <= threshold <= 1:
            raise ValueError
        if type(candidates) is not int or candidates != 3:
            raise ValueError
        if not internal_path(config["base_path"]):
            raise ValueError
        # Do not copy settings: it may contain secrets in a real pack.
        report["ask_config"] = {"threshold": threshold, "candidates": candidates,
                                "base_path": config["base_path"]}
    except (OSError, UnicodeError, ValueError, KeyError, TypeError):
        issue("errors", "INVALID_ASK_SETTINGS", "settings")

    for name, key in [("intents", "intent_key"), ("qa", "qa_key"),
                      ("documents", "title"), ("businesses", "name")]:
        seen = set()
        for index, row in enumerate(tables[name], 2):
            if not row[key] or row[key] in seen:
                issue("errors", "EMPTY_OR_DUPLICATE_KEY", name, index)
            seen.add(row[key])

    intents = {row["intent_key"]: row for row in tables["intents"]}
    qa = {row["qa_key"]: row for row in tables["qa"]}
    docs = {row["title"]: row for row in tables["documents"]}
    businesses = {row["name"] for row in tables["businesses"]}
    for name in ("intents", "qa", "documents"):
        for index, row in enumerate(tables[name], 2):
            if not row["business"]:
                issue("warnings", "EMPTY_BUSINESS_SEMANTICS_UNCONFIRMED", name, index)
            elif any(value not in businesses for value in row["business"].split(";")):
                issue("errors", "UNKNOWN_BUSINESS", name, index)

    for index, row in enumerate(tables["intents"], 2):
        kind, target = row["target_type"], row["target"]
        valid = ((kind == "QA" and target in qa) or (kind == "DOC" and target in docs)
                 or (kind == "SCREEN" and internal_path(target)))
        if not valid:
            issue("errors", "INVALID_TARGET", "intents", index)
    for index, row in enumerate(tables["examples"], 2):
        if row["intent_key"] not in intents or not row["example"].strip():
            issue("errors", "INVALID_EXAMPLE", "examples", index)
    for index, row in enumerate(tables["eval"], 2):
        if (row["expected_intent"] not in set(intents) | {"답 없음", "개인정보 경고"}
                or not row["question"].strip()):
            issue("errors", "INVALID_EVAL_ROW", "eval", index)
    for index, row in enumerate(tables["qa"], 2):
        if row["source_doc"] not in docs:
            issue("errors", "UNKNOWN_SOURCE_DOCUMENT", "qa", index)
        if not row["source_page"].isdigit() or int(row["source_page"]) < 1:
            issue("errors", "INVALID_SOURCE_PAGE", "qa", index)
        if not row["question"].strip() or not row["answer"].strip():
            issue("errors", "EMPTY_QA_CONTENT", "qa", index)
        if not any(i["target_type"] == "QA" and i["target"] == row["qa_key"]
                   for i in intents.values()):
            issue("warnings", "UNLINKED_QA", "qa", index)

    document_root = (pack / "08_문서").resolve()
    for index, row in enumerate(tables["documents"], 2):
        try:
            date.fromisoformat(row["effective_date"])
        except ValueError:
            issue("errors", "INVALID_DOCUMENT_DATE", "documents", index)
        if bool(row["file"]) == bool(row["url"]):
            issue("errors", "EXPECTED_FILE_OR_URL", "documents", index)
        if row["file"]:
            path = (document_root / row["file"]).resolve()
            if not path.is_relative_to(document_root):
                issue("errors", "DOCUMENT_PATH_ESCAPE", "documents", index)
            elif path.suffix.lower() != ".pdf" or not path.is_file():
                issue("errors", "MISSING_OR_NON_PDF", "documents", index)
            else:
                record(path)
        if row["url"]:
            try:
                parsed = urlsplit(row["url"])
                if parsed.scheme not in ("http", "https") or not parsed.hostname:
                    raise ValueError
            except ValueError:
                issue("errors", "INVALID_DOCUMENT_URL", "documents", index)

    example_counts = Counter(row["intent_key"] for row in tables["examples"])
    for index, row in enumerate(tables["intents"], 2):
        if not example_counts[row["intent_key"]]:
            issue("errors", "INTENT_WITHOUT_EXAMPLES", "intents", index)
    report["examples_per_intent"] = dict(example_counts)
    report["eval_labels"] = dict(Counter(row["expected_intent"] for row in tables["eval"]))
    report["exact_normalized_train_eval_overlap"] = len(
        {normalize(row["example"]) for row in tables["examples"]}
        & {normalize(row["question"]) for row in tables["eval"]})
    report["not_checked"] = ["PDF text/page bounds/content truth", "business empty semantics",
                             "authentication/authorization", "operating Mac performance",
                             "non-ask pack files", "semantic train/eval near-duplicates"]
    return report, tables