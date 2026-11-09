import unittest
from unittest.mock import Mock

import test_condition_rules as fixtures
from ask_lab.reviewed_conditions import ReviewedConditionRules, ReviewedLocalQuestionFlow
from ask_lab.local_flow import LocalScope


class ReviewedConditionTests(unittest.TestCase):
    def setUp(self):
        self.fixture = fixtures.ConditionRuleTests()
        self.fixture.setUp()
        self.addCleanup(self.fixture.doCleanups)
        self.fixture.payload['reviewed_holds'] = [{
            'intent_key': 'expense',
            'reason': 'CONDITION_MISSING', 'forms': ['조건 미상 질문'],
            'message': '처리 조건을 확인해 주세요.'}]
        self.fixture.write()

    def resolver(self):
        return ReviewedConditionRules(self.fixture.path)

    def resolve(self, question, resolver=None, intent='expense'):
        return (resolver or self.resolver()).resolve(question, intent, self.fixture.catalog, self.fixture.scope)

    def test_known_hold_has_reviewed_reason_without_final_answer(self):
        result = self.resolve('조건 미상 질문')
        self.assertEqual(result['status'], 'REVIEW_REQUIRED')
        self.assertEqual(result['reason'], 'CONDITION_MISSING')
        self.assertTrue(result['reviewed_hold'])
        self.assertNotIn('qa_reference', result)
        self.assertNotIn('confidence', result)

    def test_unseen_expression_retains_unreviewed_reason(self):
        result = self.resolve('조건 미상 질문 그리고 신청해줘')
        self.assertEqual(result['reason'], 'EXPRESSION_NOT_REVIEWED')
        self.assertNotIn('message', result)

    def test_positive_reference_and_wrong_intent_are_not_overridden(self):
        self.assertEqual(self.resolve('명시 개인 업무 질문')['status'], 'QA_REFERENCE')
        self.assertEqual(self.resolve('명시 개인 업무 질문', intent='business_trip')['reason'], 'INTENT_CONDITION_CONFLICT')
        self.assertEqual(self.resolve('조건 미상 질문', intent='business_trip')['reason'], 'INTENT_CONDITION_CONFLICT')

    def test_collision_with_positive_or_other_hold_is_rejected(self):
        for forms in [['명시 개인 업무 질문'], ['조건 미상 질문', '조건미상질문?']]:
            self.fixture.payload['reviewed_holds'][0]['forms'] = forms
            self.fixture.write()
            with self.assertRaises(ValueError):
                self.resolver()

    def test_invalid_reason_and_empty_message_fail(self):
        for field, value in [('reason', 'NO_REGULATION'), ('message', ''), ('forms', 'wrong')]:
            with self.subTest(field=field):
                before = self.fixture.payload['reviewed_holds'][0][field]
                self.fixture.payload['reviewed_holds'][0][field] = value
                self.fixture.write()
                with self.assertRaises(ValueError):
                    self.resolver()
                self.fixture.payload['reviewed_holds'][0][field] = before

    def test_privacy_precedes_source_and_hold_lookup(self):
        self.fixture.catalog.validate = Mock(side_effect=AssertionError('must not run'))
        self.assertEqual(self.resolve('900101-1234567')['status'], 'PRIVACY_WARNING')
        self.fixture.catalog.validate.assert_not_called()

    def test_stale_rule_and_source_errors_propagate(self):
        resolver = self.resolver()
        with self.fixture.path.open('a', encoding='utf-8') as stream:
            stream.write(' ')
        with self.assertRaises(ValueError):
            self.resolve('조건 미상 질문', resolver)
        self.fixture.write()
        self.fixture.catalog.validate.side_effect = PermissionError('scope denied')
        with self.assertRaises(PermissionError):
            self.resolve('조건 미상 질문')

    def test_hold_limit_cannot_bypass_composition_limit(self):
        class Limited(ReviewedConditionRules):
            MAX_EXPRESSIONS = 3
        with self.assertRaises(ValueError):
            Limited(self.fixture.path)


    def flow(self, factory):
        return ReviewedLocalQuestionFlow(self.fixture.catalog, factory, self.resolver())

    def test_reviewed_route_uses_configured_intent_without_model_or_fake_score(self):
        factory = Mock(side_effect=AssertionError('model must not run'))
        flow = self.flow(factory)
        result = flow.begin('명시 개인 업무 질문', self.fixture.scope)
        self.assertEqual(result['qa_reference']['qa_key'], 'QA-10b')
        self.assertEqual(result['routing'], 'SOURCE_BOUND_REVIEWED_EXPRESSION')
        for key in ['score', 'confidence', 'ticket', 'logId']:
            self.assertNotIn(key, result)
        factory.assert_not_called()

    def test_unreviewed_question_retains_candidate_selection_and_hold_reason(self):
        factory = lambda examples: lambda q: [{'intent_key': 'expense', 'score': .9}]
        flow = self.flow(factory)
        result = flow.begin('조건 미상 질문', self.fixture.scope)
        self.assertEqual(result['status'], 'CANDIDATES')
        hold = flow.select(result['ticket'], 'expense', self.fixture.scope)
        self.assertEqual(hold['reason'], 'CONDITION_MISSING')

    def test_direct_route_invalidates_previous_pending_ticket(self):
        flow = self.flow(lambda examples: lambda q: [{'intent_key': 'expense', 'score': .9}])
        ticket = flow.begin('조건 미상 질문', self.fixture.scope)['ticket']
        flow.begin('명시 개인 업무 질문', self.fixture.scope)
        with self.assertRaises(PermissionError):
            flow.select(ticket, 'expense', self.fixture.scope)

    def test_extra_clause_does_not_match_reviewed_prefix(self):
        flow = self.flow(lambda examples: lambda q: [{'intent_key': 'expense', 'score': .9}])
        begin = flow.begin('명시 개인 업무 질문 그리고 처리해줘', self.fixture.scope)
        self.assertEqual(begin['status'], 'CANDIDATES')
        self.assertEqual(flow.select(begin['ticket'], 'expense', self.fixture.scope)['reason'], 'EXPRESSION_NOT_REVIEWED')

    def test_direct_route_privacy_precedes_catalog_and_model(self):
        factory = Mock(side_effect=AssertionError('model must not run'))
        flow = self.flow(factory)
        self.fixture.catalog.validate.side_effect = AssertionError('scope must not run')
        self.assertEqual(flow.begin('900101-1234567', self.fixture.scope)['status'], 'PRIVACY_WARNING')
        factory.assert_not_called()

    def test_direct_route_cannot_bypass_qa_permission_or_stale_rule(self):
        factory = Mock(side_effect=AssertionError('no fallback on errors'))
        flow = self.flow(factory)
        scope = LocalScope('source-v1', self.fixture.scope.intent_keys, frozenset(),
                           self.fixture.scope.doc_ids, frozenset())
        with self.assertRaises(PermissionError):
            flow.begin('명시 개인 업무 질문', scope)
        with self.fixture.path.open('a', encoding='utf-8') as stream:
            stream.write(' ')
        with self.assertRaises(ValueError):
            flow.begin('조건 미상 질문', self.fixture.scope)
        factory.assert_not_called()

    def test_unreviewed_model_failure_propagates(self):
        def ranker(question):
            raise RuntimeError('model failed')
        flow = self.flow(lambda examples: ranker)
        with self.assertRaises(RuntimeError):
            flow.begin('새 질문', self.fixture.scope)
        self.assertIsNone(flow.fallback.pending)

    def test_explicit_resolver_is_required(self):
        with self.assertRaises(ValueError):
            ReviewedLocalQuestionFlow(self.fixture.catalog, Mock(), None)


if __name__ == '__main__':
    unittest.main()
