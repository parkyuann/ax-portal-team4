import unittest
import test_condition_rules as fixture_module

from ask_lab.condition_composition import ComposedConditionRules
from ask_lab.condition_rules import ExactConditionRules


class ConditionCompositionTests(unittest.TestCase):
    def setUp(self):
        self.fixture = fixture_module.ConditionRuleTests()
        self.fixture.setUp()
        self.addCleanup(self.fixture.doCleanups)
        self.fixture.payload["rules"][0]["literal_templates"] = [
            [["명시"], ["개인", "추가개인"], ["업무 질문", "업무 추가질문"]]]
        self.fixture.write()

    def composed(self):
        return ComposedConditionRules(self.fixture.path)

    def test_full_literal_combinations_keep_same_verified_qa(self):
        resolver = self.composed()
        for person in ["개인", "추가개인"]:
            for request in ["업무 질문", "업무 추가질문"]:
                result = resolver.resolve("명시 " + person + " " + request, "expense",
                                          self.fixture.catalog, self.fixture.scope)
                self.assertEqual(result["qa_reference"]["qa_key"], "QA-10b")
                self.assertTrue(result["reference_only"])

    def test_exact_resolver_does_not_silently_enable_composition(self):
        result = ExactConditionRules(self.fixture.path).resolve("명시 추가개인 업무 질문", "expense",
                                                                self.fixture.catalog, self.fixture.scope)
        self.assertEqual(result["status"], "REVIEW_REQUIRED")

    def test_missing_negated_compound_and_unlisted_parts_remain_held(self):
        resolver = self.composed()
        for question in ["명시 업무 질문", "명시 개인 아닌 업무 질문", "명시 개인 업무 질문과 다른 질문",
                         "명시 개인 업무 질문 처리해줘", "명시 다른개인 업무 질문"]:
            self.assertEqual(resolver.resolve(question, "expense", self.fixture.catalog,
                                             self.fixture.scope)["status"], "REVIEW_REQUIRED")

    def test_collision_between_rules_is_rejected(self):
        self.fixture.payload["rules"][1]["literal_templates"] = [[["명시"], ["개인"], ["업무 질문"]]]
        self.fixture.write()
        with self.assertRaises(ValueError):
            self.composed()

    def test_combinatorial_growth_is_bounded(self):
        self.fixture.payload["rules"][0]["literal_templates"] = [[[str(i) for i in range(9)],
                                                                 [str(i) for i in range(9)]]]
        self.fixture.write()
        with self.assertRaises(ValueError):
            self.composed()

    def test_empty_or_nonliteral_parts_are_rejected(self):
        for template in [[], [[]], [[None]], [[""]], "not-a-list"]:
            self.fixture.payload["rules"][0]["literal_templates"] = [template]
            self.fixture.write()
            with self.assertRaises(ValueError):
                self.composed()

    def test_source_scope_checks_are_inherited(self):
        resolver = self.composed()
        self.fixture.qa["QA-10b"]["answer"] = "changed"
        with self.assertRaises(ValueError):
            resolver.resolve("명시 추가개인 업무 질문", "expense", self.fixture.catalog, self.fixture.scope)

    def test_whole_expression_is_anchored_and_no_score_is_invented(self):
        resolver = self.composed()
        result = resolver.resolve("명시추가개인업무질문?", "expense", self.fixture.catalog, self.fixture.scope)
        self.assertEqual(result["matched_by"], "LITERAL_COMPOSITION")
        self.assertNotIn("confidence", result)
        self.assertEqual(resolver.resolve("앞말 명시추가개인업무질문?", "expense", self.fixture.catalog,
                                         self.fixture.scope)["status"], "REVIEW_REQUIRED")


if __name__ == "__main__":
    unittest.main()
