import csv
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from ask_lab.audit import SCHEMAS, audit
from ask_lab.baseline import evaluate, features, privacy_warning, rank


class AuditTests(unittest.TestCase):
    def setUp(self):
        self.temp_parent = (Path(__file__).resolve().parent / ".tmp").resolve()
        self.temp_parent.mkdir(exist_ok=True)
        self.tmp = tempfile.TemporaryDirectory(dir=self.temp_parent)
        self.root = Path(self.tmp.name)
        self.addCleanup(self.cleanup_fixture)
        self.rows = {
            "intents": [["leave", "휴가", "사업 1", "QA", "Q1"]],
            "examples": [["leave", "휴가 신청"]],
            "qa": [["Q1", "사업 1", "휴가 신청", "등록 안내", "문서", "1"]],
            "eval": [["휴가 방법", "leave"]],
            "documents": [["문서", "규정", "사업 1", "2026-10-01", "test.pdf", ""]],
            "businesses": [["사업 1", "1", "Y"]],
        }
        for name in self.rows:
            self.write(name)
        (self.root / "08_문서/test.pdf").write_bytes(b"fixture-not-a-real-pdf")
        (self.root / "06_설정").mkdir()
        (self.root / "06_설정/settings.json").write_text(json.dumps({
            "ask_confidence_threshold": 0.6, "ask_candidates": 3, "base_path": "/portal",
            "test_login_password": "do-not-echo-this-secret"}), encoding="utf-8")

    def cleanup_fixture(self):
        # TemporaryDirectory recursively removes only this verified fixture directory.
        if not self.root.resolve().is_relative_to(self.temp_parent) or self.root.resolve() == self.temp_parent:
            raise RuntimeError("Unexpected fixture cleanup target")
        self.tmp.cleanup()

    def write(self, name, reversed_columns=False):
        relative, schema = SCHEMAS[name]
        path = self.root / relative
        path.parent.mkdir(exist_ok=True, parents=True)
        header = schema.split(",")
        rows = self.rows[name]
        if reversed_columns:
            header = header[::-1]
            rows = [row[::-1] for row in rows]
        with path.open("w", encoding="utf-8-sig", newline="") as stream:
            writer = csv.writer(stream)
            writer.writerow(header)
            writer.writerows(rows)

    def codes(self):
        report, _ = audit(self.root)
        return {item["code"] for item in report["errors"]}

    def test_reordered_columns_and_no_settings_secret_copy(self):
        self.write("qa", reversed_columns=True)
        report, _ = audit(self.root)
        self.assertEqual(report["errors"], [])
        self.assertNotIn("do-not-echo-this-secret", json.dumps(report))

    def test_broken_reference_and_duplicate_key_rejected(self):
        self.rows["intents"][0][-1] = "missing"
        self.rows["qa"].append(self.rows["qa"][0])
        self.write("intents")
        self.write("qa")
        self.assertTrue({"INVALID_TARGET", "EMPTY_OR_DUPLICATE_KEY"} <= self.codes())

    def test_path_traversal_never_hashed(self):
        (self.root / "outside.pdf").write_bytes(b"outside")
        self.rows["documents"][0][-2] = "../outside.pdf"
        self.write("documents")
        report, _ = audit(self.root)
        self.assertIn("DOCUMENT_PATH_ESCAPE", {e["code"] for e in report["errors"]})
        self.assertNotIn("outside.pdf", report["manifest"])

    def test_unknown_eval_label_is_not_silently_scored(self):
        self.rows["eval"][0][-1] = "unknown"
        self.write("eval")
        self.assertIn("INVALID_EVAL_ROW", self.codes())


class BaselineTests(unittest.TestCase):
    def test_privacy_gate_prevents_retrieval_and_raw_output(self):
        number = "900101-1234567"
        tables = {"intents": [{"intent_key": "leave"}],
                  "examples": [{"intent_key": "leave", "example": "휴가"}],
                  "eval": [{"question": f"주민번호 {number}", "expected_intent": "개인정보 경고"}]}
        with patch("ask_lab.baseline.rank", side_effect=AssertionError("must not search")):
            results, metrics = evaluate(tables)
        self.assertEqual(results[0]["status"], "PRIVACY_WARNING")
        self.assertNotIn(number, json.dumps(results))
        self.assertEqual(metrics["groups"]["privacy"]["correct"], 1)

    def test_privacy_policy_question_not_blocked_by_word_only(self):
        self.assertFalse(privacy_warning("주민번호를 메신저로 보내도 되나요?"))
        self.assertTrue(privacy_warning("연락처 010-1234-5678"))
        self.assertTrue(privacy_warning("계좌번호 110-123-456789"))

    def test_duplicate_examples_do_not_fill_all_three_slots(self):
        index = [("a", features("휴가 신청"))] * 5 + [("b", features("휴가 절차"))]
        candidates = rank("휴가", index)
        self.assertEqual(len({r["intent_key"] for r in candidates}), len(candidates))
        self.assertEqual(len(candidates), 2)

    def test_retrieval_errors_remain_in_denominator(self):
        tables = {"intents": [{"intent_key": "a"}], "examples": [],
                  "eval": [{"question": "휴가", "expected_intent": "a"}]}
        with patch("ask_lab.baseline.rank", side_effect=RuntimeError("raw input")):
            results, metrics = evaluate(tables)
        self.assertEqual(metrics["groups"]["ordinary"],
                         {"total": 1, "top3_hits": 0, "errors": 1, "top3_rate": 0.0})
        self.assertEqual(results[0]["status"], "ERROR")
        self.assertNotIn("raw input", json.dumps(results))


if __name__ == "__main__":
    unittest.main()
