import csv
import io
import unittest

from tools.replay_portal_evaluation import (
    REVIEW_COLUMNS,
    observation_sha256,
    read_cases,
    review_template,
    score_review,
)


class PortalEvaluationReviewTest(unittest.TestCase):
    def test_input_requires_the_provided_csv_contract(self):
        self.assertEqual(len(read_cases(b"question,expected_intent\nExample,intent\n")), 1)
        with self.assertRaises(ValueError):
            read_cases(b"question,expected_intent\nExample,\n")

    def test_only_reviewed_direct_responses_enter_accuracy_denominator(self):
        observation = {"rows": [
            {"caseId": "E001", "expected": "policy", "autoIntent": True},
            {"caseId": "E002", "expected": "trip", "autoIntent": True},
            {"caseId": "E003", "expected": "expense", "autoIntent": False},
        ]}
        template = io.StringIO()
        review_template(observation, template)
        template.seek(0)
        self.assertEqual(score_review(observation, template)["pending"], 2)

        reviewed = io.StringIO()
        writer = csv.writer(reviewed)
        writer.writerow(REVIEW_COLUMNS)
        digest = observation_sha256(observation)
        writer.writerow(["E001", digest, "YES"])
        writer.writerow(["E002", digest, ""])
        reviewed.seek(0)
        self.assertEqual(score_review(observation, reviewed), {
            "direct": 2, "reviewed": 1, "correct": 1, "incorrect": 0,
            "pending": 1, "accuracyAmongReviewed": 1.0,
        })

    def test_changed_observation_cannot_reuse_review(self):
        observation = {"rows": [{"caseId": "E001", "expected": "policy", "autoIntent": True}]}
        template = io.StringIO()
        review_template(observation, template)
        template.seek(0)
        observation["rows"][0]["expected"] = "other"
        with self.assertRaises(ValueError):
            score_review(observation, template)
