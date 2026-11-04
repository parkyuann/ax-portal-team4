import json
import unittest
from unittest.mock import Mock

from ask_lab.calibration import gate, score_rows, select_threshold, summarize


def scored(expected, score, key="a", status="SCORED", eligible="YES"):
    return {"threshold_eligible": eligible, "expected_gate": expected,
            "acceptable_intents": ["a"], "candidates": [{"intent_key": key, "score": score}],
            "top1_score": score, "status": status, "decision_layer": "test"}


class CalibrationTests(unittest.TestCase):
    def test_selection_tie_is_deterministic_and_inclusive(self):
        chosen, _ = select_threshold([scored("CANDIDATES", .8), scored("NO_EVIDENCE", .6)])
        self.assertEqual(chosen["threshold"], .601)
        self.assertEqual(chosen["balanced_gate_accuracy"], 1)
        self.assertEqual(gate(scored("CANDIDATES", .601), .601), "CANDIDATES")
        self.assertEqual(gate(scored("CANDIDATES", .600999), .601), "NO_EVIDENCE")

    def test_balanced_objective_and_safety_tie_break_not_raw_accuracy(self):
        rows = [scored("CANDIDATES", .7)] * 9 + [scored("NO_EVIDENCE", .8)]
        chosen, _ = select_threshold(rows)
        # Accept all and reject all both score .5; fewer unsupported acceptances wins.
        self.assertEqual(chosen["threshold"], .801)
        self.assertEqual(chosen["supported_rejected"], 9)

    def test_errors_remain_in_denominator_and_stop_selection(self):
        rows = [scored("CANDIDATES", .8, status="ERROR"), scored("NO_EVIDENCE", .2)]
        m = summarize(rows, .6)
        self.assertEqual(m["eligible_total"], 2)
        self.assertEqual(m["supported_total"], 1)
        self.assertEqual(m["inference_errors"], 1)
        self.assertEqual(m["balanced_gate_accuracy"], .5)
        with self.assertRaises(ValueError):
            select_threshold(rows)

    def test_correct_gate_does_not_imply_correct_intent_or_policy(self):
        m = summarize([scored("CANDIDATES", .9, key="wrong"),
                       scored("NO_EVIDENCE", .2),
                       scored("REVIEW_REQUIRED", .9, status="POLICY_NOT_IMPLEMENTED", eligible="NO")], .6)
        self.assertEqual(m["balanced_gate_accuracy"], 1)
        self.assertEqual(m["supported_top3_hits_after_gate"], 0)
        self.assertEqual(m["gate_and_intent_correct"], 1)
        self.assertEqual(m["eligible_total"], 2)
        self.assertEqual(m["policy_not_implemented"], 1)

    def test_privacy_and_policy_cases_are_not_encoded_or_logged(self):
        row = {"case_id": "x", "split": "calibration", "expected_gate": "NO_EVIDENCE",
               "threshold_eligible": "YES", "decision_layer": "test", "acceptable_intents": "",
               "question": "900101-1234567"}
        ranker = Mock(side_effect=AssertionError("must not encode"))
        results = score_rows([row, {**row, "threshold_eligible": "NO"}], ranker)
        ranker.assert_not_called()
        self.assertEqual([r["status"] for r in results], ["PRIVACY_WARNING", "POLICY_NOT_IMPLEMENTED"])
        self.assertNotIn(row["question"], json.dumps(results))


if __name__ == "__main__":
    unittest.main()
