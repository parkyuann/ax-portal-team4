"""Opt-in exact-expression experiment. No LLM, fuzzy extraction or default values."""
import json
import re
import unicodedata
from pathlib import Path

from .audit import digest
from .baseline import privacy_warning
from .local_flow import fingerprint


def expression_key(question):
    # Only space and a single terminal question mark are interchangeable.
    # In particular, do not delete negation, punctuation inside a sentence or
    # arbitrary words, and do not perform substring matching.
    return re.sub(r"\s+", "", unicodedata.normalize("NFC", question)).removesuffix("?")


class ExactConditionRules:
    """Explicit experimental resolver, supplied by the caller; disabled by default.

    The rule file contains reviewed expressions and source bindings, never Python
    expressions or executable predicates. Its status does not imply deployment
    approval. Source/permission/model errors remain errors, not NO_ANSWER.
    """
    def __init__(self, rule_file):
        self.path = Path(rule_file)
        self.version = digest(self.path)
        payload = json.loads(self.path.read_text(encoding="utf-8"))
        if (payload.get("schema_version") != 1
                or payload.get("status") != "EXPERIMENT_ONLY_SOURCE_REVIEWED"):
            raise ValueError("Unsupported/unauthorized rule configuration")
        self.ruleset_id = payload["ruleset_id"]
        self.expressions = {}
        seen_ids = set()
        for rule in payload["rules"]:
            if rule["rule_id"] in seen_ids or rule["intent_key"] not in ("expense", "business_trip"):
                raise ValueError("Duplicate rule or unsupported intent")
            seen_ids.add(rule["rule_id"])
            if not rule["conditions"] or not all(isinstance(k, str) and isinstance(v, str)
                                                  for k, v in rule["conditions"].items()):
                raise ValueError("Explicit string conditions required")
            target = rule["target"]
            if (target["kind"] not in ("QA", "DOC") or type(target["page"]) is not int
                    or target["page"] < 1 or not target["quote"].strip()
                    or not re.fullmatch(r"[0-9a-f]{64}", target["pdf_sha256"])):
                raise ValueError("Invalid rule source")
            if target["kind"] == "QA" and not re.fullmatch(r"[0-9a-f]{64}", target["qa_record_sha256"]):
                raise ValueError("Q&A source binding required")
            if not rule["forms"]:
                raise ValueError("Reviewed full expressions required")
            for form in rule["forms"]:
                if not isinstance(form, str) or not form.strip() or len(form) > 1000:
                    raise ValueError("Invalid expression")
                key = expression_key(form)
                if key in self.expressions:
                    raise ValueError("Ambiguous/duplicate normalized expression")
                self.expressions[key] = rule
        if not self.expressions:
            raise ValueError("Empty rule set")

    def resolve(self, question, intent_key, catalog, scope):
        if privacy_warning(question):
            return {"status": "PRIVACY_WARNING", "reference_only": True}
        if not question.strip() or len(question) > 1000:
            raise ValueError("Invalid question")
        catalog.validate(scope)
        if intent_key not in scope.intent_keys:
            raise PermissionError("Selected intent not in scope")
        if digest(self.path) != self.version:
            raise ValueError("Rule file changed; reload required")
        common = {"intent_key": intent_key, "reference_only": True,
                  "content_version": catalog.content_version, "rule_version": self.version,
                  "experimental": True}
        rule = self.expressions.get(expression_key(question))
        if rule is None:
            return {**common, "status": "REVIEW_REQUIRED", "reason": "EXPRESSION_NOT_REVIEWED"}
        if intent_key != rule["intent_key"]:
            return {**common, "status": "REVIEW_REQUIRED", "reason": "INTENT_CONDITION_CONFLICT"}
        target = rule["target"]
        doc = catalog.documents.get(target["document_title"])
        if doc is None:
            raise ValueError("Rule document missing")
        if doc["doc_id"] not in scope.doc_ids:
            raise PermissionError("Rule document not in scope")
        if (doc["status"] != "EXTRACTED" or doc["pdf_sha256"] != target["pdf_sha256"]
                or target["page"] > doc["page_count"]):
            raise ValueError("Rule document version/page mismatch")
        norm = lambda text: "".join(text.split())
        bound = [chunk for chunk in catalog.document_search.chunks
                 if chunk["doc_id"] == doc["doc_id"] and chunk["page"] == target["page"]
                 and chunk["pdf_sha256"] == target["pdf_sha256"]
                 and norm(target["quote"]) in norm(chunk["text"])]
        if not bound:
            raise ValueError("Verified rule quote absent from current chunks")
        common.update(rule_id=rule["rule_id"], request_item=rule["request_item"],
                      explicit_conditions=dict(rule["conditions"]),
                      connection_method="EXACT_REVIEWED_EXPRESSION_AND_BOUND_SOURCE")
        source = {"doc_id": doc["doc_id"], "title": doc["document_title"],
                  "page": target["page"], "pdf_sha256": target["pdf_sha256"],
                  "matched_quote": target["quote"]}
        if target["kind"] == "QA":
            key = target["qa_key"]
            if key not in scope.qa_keys:
                raise PermissionError("Rule Q&A not in scope")
            if key not in catalog.qa or fingerprint(catalog.qa[key]) != target["qa_record_sha256"]:
                raise ValueError("Rule Q&A changed; re-review required")
            reference = catalog.qa_reference(key, scope)
            if (reference["source"]["doc_id"] != doc["doc_id"]
                    or reference["source"]["page"] != target["page"]):
                raise ValueError("Rule and Q&A source disagree")
            return {**common, "status": "QA_REFERENCE", "qa_reference": reference, "evidence": source}
        # Directly connect the verified source chunk, without fabricating a score
        # or a new Q&A. The original full passage and exception context remain.
        return {**common, "status": "DOCUMENT_REFERENCES", "passages": [dict(bound[0])], "evidence": source}
