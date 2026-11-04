import json
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock

from ask_lab.condition_rules import ExactConditionRules
from ask_lab.local_flow import LocalQuestionFlow, LocalScope, fingerprint


class ConditionRuleTests(unittest.TestCase):
    def setUp(self):
        parent = (Path(__file__).parent / ".tmp").resolve()
        parent.mkdir(exist_ok=True)
        self.tmp = tempfile.TemporaryDirectory(dir=parent)
        def cleanup():
            target = Path(self.tmp.name).resolve()
            if not target.is_relative_to(parent) or target == parent:
                raise ValueError("Unexpected test cleanup path")
            self.tmp.cleanup()
        self.addCleanup(cleanup)
        self.path = Path(self.tmp.name) / "rules.json"
        self.qa = {key: {"answer": f"시험 참고 {page}", "page": page}
                   for key, page in [("QA-10b", 3), ("QA-10", 2)]}
        self.doc = {"doc_id": "D02", "document_title": "시험 문서", "status": "EXTRACTED",
                    "pdf_sha256": "a" * 64, "page_count": 3}
        self.chunks = [{"doc_id": "D02", "page": i, "pdf_sha256": "a" * 64,
                        "text": f"시험 근거 {i}", "chunk_id": f"c{i}"} for i in (1, 2, 3)]
        self.catalog = SimpleNamespace(content_version="source-v1", validate=Mock(), qa=self.qa,
                                       documents={"시험 문서": self.doc},
                                       document_search=SimpleNamespace(chunks=self.chunks),
                                       intents={"expense": {"name": "경비", "target": "QA-10"},
                                                "business_trip": {"name": "출장", "target": "QA-09"}},
                                       tables={"examples": [{"intent_key": "expense", "example": "시험"}]})
        self.catalog.qa_reference = lambda key, scope: {
            "qa_key": key, "text": self.qa[key]["answer"],
            "source": {"doc_id": "D02", "page": self.qa[key]["page"]}}
        self.scope = LocalScope("source-v1", frozenset(["expense", "business_trip"]),
                                frozenset(self.qa), frozenset(["D02"]), frozenset())
        rules = []
        for key, form, kind, page, qa_key in [
            ("personal", "명시 개인 업무 질문", "QA", 3, "QA-10b"),
            ("corporate", "명시 법인 질문", "QA", 2, "QA-10"),
            ("overseas", "명시 해외 질문", "DOC", 1, None)]:
            target = {"kind": kind, "document_title": "시험 문서", "pdf_sha256": "a" * 64,
                      "page": page, "quote": f"시험 근거 {page}"}
            if qa_key:
                target.update(qa_key=qa_key, qa_record_sha256=fingerprint(self.qa[qa_key]))
            rules.append({"rule_id": key, "intent_key": "business_trip" if key == "overseas" else "expense",
                          "request_item": "시험 요청", "conditions": {"condition": key},
                          "forms": [form], "target": target})
        self.payload = {"schema_version": 1, "status": "EXPERIMENT_ONLY_SOURCE_REVIEWED",
                        "ruleset_id": "synthetic-test", "rules": rules}
        self.write()

    def write(self):
        self.path.write_text(json.dumps(self.payload, ensure_ascii=False), encoding="utf-8")
        self.resolver = ExactConditionRules(self.path)

    def resolve(self, question="명시 개인 업무 질문", intent="expense", scope=None):
        return self.resolver.resolve(question, intent, self.catalog, scope or self.scope)

    def test_personal_links_qa10b_and_preserves_reference_only(self):
        result = self.resolve()
        self.assertEqual(result["status"], "QA_REFERENCE")
        self.assertEqual(result["qa_reference"]["qa_key"], "QA-10b")
        self.assertEqual(result["evidence"]["page"], 3)
        self.assertTrue(result["reference_only"])
        self.assertNotIn("confidence", result)

    def test_corporate_links_qa10(self):
        self.assertEqual(self.resolve("명시 법인 질문")["qa_reference"]["qa_key"], "QA-10")

    def test_overseas_connects_bound_passage_not_qa09_or_fabricated_score(self):
        result = self.resolve("명시 해외 질문", "business_trip")
        self.assertEqual(result["status"], "DOCUMENT_REFERENCES")
        self.assertEqual(result["passages"][0]["page"], 1)
        self.assertNotIn("qa_reference", result)
        self.assertNotIn("score", result["passages"][0])

    def test_only_whitespace_and_terminal_question_mark_are_normalized(self):
        self.assertEqual(self.resolve(" 명시개인 업무질문 ? ")["status"], "QA_REFERENCE")
        self.assertEqual(self.resolve("명시 개인 업무 질문??")["status"], "REVIEW_REQUIRED")

    def test_negation_compound_missing_and_unregistered_forms_hold(self):
        for question in ["개인 질문", "명시 개인 업무 질문이 아님", "명시 개인 업무 질문과 명시 법인 질문",
                         "명시 개인 업무 질문 지급됐나요", "명시 개인 업무 질문 말고", "명시 해외 질문 취소"]:
            with self.subTest(question=question):
                result = self.resolve(question)
                self.assertEqual(result["status"], "REVIEW_REQUIRED")
                self.assertNotIn("qa_reference", result)

    def test_wrong_selected_intent_holds_even_when_expression_matches(self):
        self.assertEqual(self.resolve(intent="business_trip")["reason"], "INTENT_CONDITION_CONFLICT")

    def test_privacy_blocks_before_source_or_scope_check(self):
        self.catalog.validate.side_effect = AssertionError("must not run")
        self.assertEqual(self.resolve("900101-1234567")["status"], "PRIVACY_WARNING")
        self.catalog.validate.assert_not_called()

    def test_document_and_qa_scope_denials_are_not_noanswer(self):
        for docs, qa in [(frozenset(), self.scope.qa_keys), (self.scope.doc_ids, frozenset())]:
            with self.assertRaises(PermissionError):
                self.resolve(scope=LocalScope("source-v1", self.scope.intent_keys, qa, docs, frozenset()))

    def test_changed_qa_is_error_not_old_reference(self):
        self.qa["QA-10b"]["answer"] = "changed"
        with self.assertRaises(ValueError):
            self.resolve()

    def test_changed_pdf_or_missing_quote_is_error(self):
        self.doc["pdf_sha256"] = "b" * 64
        with self.assertRaises(ValueError):
            self.resolve()
        self.doc["pdf_sha256"] = "a" * 64
        self.chunks[2]["text"] = "quote missing"
        with self.assertRaises(ValueError):
            self.resolve()

    def test_duplicate_expression_rejects_ambiguous_registry(self):
        self.payload["rules"][1]["forms"] = ["명시 개인 업무 질문"]
        with self.assertRaises(ValueError):
            self.write()

    def test_rule_file_change_invalidates_loaded_resolver(self):
        with self.path.open("a", encoding="utf-8") as stream:
            stream.write(" ")
        with self.assertRaises(ValueError):
            self.resolve()

    def test_flow_default_hold_and_explicit_opt_in(self):
        factory = lambda ex: lambda q: [{"intent_key": "expense", "score": .9}]
        for resolver, expected in [(None, "REVIEW_REQUIRED"), (self.resolver, "QA_REFERENCE")]:
            flow = LocalQuestionFlow(self.catalog, factory, condition_resolver=resolver)
            ticket = flow.begin("명시 개인 업무 질문", self.scope)["ticket"]
            self.assertEqual(flow.select(ticket, "expense", self.scope)["status"], expected)

    def test_flow_resolver_error_propagates_and_consumes_ticket(self):
        factory = lambda ex: lambda q: [{"intent_key": "expense", "score": .9}]
        resolver = SimpleNamespace(resolve=Mock(side_effect=RuntimeError("injected")))
        flow = LocalQuestionFlow(self.catalog, factory, condition_resolver=resolver)
        ticket = flow.begin("명시 개인 업무 질문", self.scope)["ticket"]
        with self.assertRaises(RuntimeError):
            flow.select(ticket, "expense", self.scope)
        self.assertIsNone(flow.pending)


if __name__ == "__main__":
    unittest.main()
