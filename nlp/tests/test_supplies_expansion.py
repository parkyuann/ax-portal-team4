import unittest
from types import SimpleNamespace
from unittest.mock import patch
from ask_lab.supplies_expansion import expansion_for, supported_intent_ids
try:
    import numpy as np
    from ask_lab.ask_search_api import AskSearch, SearchRequest
except ModuleNotFoundError as error:
    if error.name not in {'numpy','pydantic','psycopg'}: raise
    np = None


class SuppliesRequestTests(unittest.TestCase):
    def test_requested_outcome_not_health_word_controls_expansion(self):
        cases = [
            ("의자 바퀴가 부러졌는데 바꿀 수 있어요?", True),
            ("허리가 아파서 회사 의자를 교체하고 싶어요", True),
            ("의자가 불편해서 허리가 아파요", False),
            ("의자 때문에 아픈 허리 치료법을 알려주세요", False),
            ("의자를 교체했는데도 아파요. 치료 방법을 알려주세요", False),
            ("회사 의자 교체 신청과 허리 치료법을 모두 알고 싶어요", False),
            ("제 카드로 산 의자값은 언제 돌려받아요?", False),
            ("의자 교체 말고 구매비 환급을 원해요", False),
            ("환급 말고 회사 의자 교체를 신청하고 싶어요", True),
            ("의자 교체는 원하지 않아요", False),
            ("의자 교체와 구매비 환급 절차를 모두 알고 싶어요", False),
            ("집에서 쓸 의자를 주문할 곳을 추천해주세요", False),
            ("포스트잇 주문하고 싶어요", True),
            ("노트북 거치대 신청 방법", True),
            ("‘의자 교체’라는 말의 의미를 설명해주세요", False),
        ]
        for question, expected in cases:
            with self.subTest(question=question):
                self.assertEqual(bool(expansion_for(question).suffix), expected)

    def test_application_and_replacement_have_different_auxiliary_queries(self):
        self.assertIn("신청", expansion_for("포스트잇 신청 방법").suffix)
        self.assertIn("반납", expansion_for("회사 의자 교체 절차").suffix)

    def test_anchor_must_be_unique_current_example_evidence(self):
        self.assertEqual(supported_intent_ids([{'intentId':'72','question':'비품 신청 방법'}]),{'72'})
        self.assertEqual(supported_intent_ids([{'intentId':'72','question':'alpha'}]),set())
        self.assertEqual(supported_intent_ids([{'intentId':'72','question':'비품 신청 방법'},
                                             {'intentId':'31','question':'문구류 신청'}]),set())


class Encoder:
    def __init__(self): self.calls=[]
    def encode(self, texts, **kwargs):
        self.calls.append(texts)
        return np.array([[1.,0.] if ('사무 비품' in t or t=='query: 비품 신청')
                         else [0.,1.] if t=='query: alpha' else [.6,.8] for t in texts])


@unittest.skipIf(np is None, 'Optional vector tests: install requirements-search-tests.txt')
class ExpansionSearchTests(unittest.TestCase):
    def test_disabled_expansion_does_not_read_missing_configuration(self):
        with patch.dict('os.environ', {'NLP_SUPPLIES_EXPANSION_CONFIG':'missing-config-for-disabled-test.json'}):
            AskSearch(SimpleNamespace(encoder=Encoder()))(self.request())
            with self.assertRaises(FileNotFoundError):
                AskSearch(SimpleNamespace(encoder=Encoder()), True)

    def request(self, examples=None, documents=None):
        return SearchRequest(businessId='1',question='허리가 아파서 회사 의자를 교체하고 싶어요',
            examples=examples if examples is not None else [{'intentId':'31','question':'alpha'},{'intentId':'72','question':'비품 신청'}],
            allowedDocumentIds=documents or [])

    def test_default_off_and_opt_in_only_rerank_supplied_ids(self):
        encoder=Encoder();indexer=SimpleNamespace(encoder=encoder,database_url='unused')
        baseline=AskSearch(indexer)(self.request())
        experiment=AskSearch(indexer,supplies_expansion_enabled=True)(self.request())
        self.assertEqual(baseline['intents'][0]['intentId'],'31')
        self.assertEqual(experiment['intents'][0]['intentId'],'72')
        self.assertEqual(baseline['modelVersion'],experiment['modelVersion'])
        self.assertEqual(baseline['contentVersion'],experiment['contentVersion'])
        self.assertEqual({h['intentId'] for h in experiment['intents']},{'31','72'})
        baseline_scores={h['intentId']:h['score'] for h in baseline['intents']}
        experiment_scores={h['intentId']:h['score'] for h in experiment['intents']}
        self.assertEqual(experiment_scores['31'],baseline_scores['31'])
        self.assertGreaterEqual(experiment_scores['72'],baseline_scores['72'])
        self.assertTrue(any(len(c)==2 for c in encoder.calls))

    def test_empty_scope_does_not_create_a_supplies_intent(self):
        encoder=Encoder()
        result=AskSearch(SimpleNamespace(encoder=encoder),True)(self.request(examples=[]))
        self.assertEqual(result['intents'],[])
        self.assertEqual(encoder.calls,[])

    def test_document_retrieval_keeps_original_query_and_allowed_ids(self):
        class Db:
            def __enter__(self): return self
            def __exit__(self,*args): pass
            def execute(self,*args): return SimpleNamespace(fetchall=lambda:[(12,)],fetchone=lambda:(None,None))
        indexer=SimpleNamespace(encoder=Encoder(),database_url='unused')
        with patch('ask_lab.ask_search_api.psycopg.connect',return_value=Db()), \
             patch('ask_lab.ask_search_api.search_passages',return_value=[]) as passages:
            AskSearch(indexer,True)(self.request(documents=['12']))
        np.testing.assert_allclose(passages.call_args.args[1],[.6,.8])
        self.assertEqual(passages.call_args.args[2],[12])

    def test_bad_auxiliary_embedding_is_failure_not_empty_results(self):
        class Broken(Encoder):
            def encode(self,texts,**kwargs):
                result=super().encode(texts,**kwargs)
                if len(texts)==2 and '사무 비품' in texts[1]: result[1]=np.nan
                return result
        with self.assertRaisesRegex(ValueError,'expanded query'):
            AskSearch(SimpleNamespace(encoder=Broken()),True)(self.request())

if __name__=='__main__': unittest.main()
