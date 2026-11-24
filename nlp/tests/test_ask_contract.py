"""Adopted wire contract: synthetic vectors/DBs, no quality or real-model claims."""
import hashlib
import json
import unittest
from types import SimpleNamespace
from unittest.mock import Mock, patch
try:
    import numpy as np
    from pydantic import ValidationError
    from ask_lab.ask_search_api import AskSearch, PrepareRequest, SearchRequest
except ModuleNotFoundError as error:
    if error.name not in {'numpy','pydantic','psycopg'}: raise
    raise unittest.SkipTest('Optional search tests: install requirements-search-tests.txt') from None

class Encoder:
    def __init__(self): self.calls=[]
    def encode(self,texts,**kwargs):
        self.calls.append(list(texts))
        return np.asarray([[1.,0.] if 'alpha' in text else [0.,1.] for text in texts])

def request(business='1',examples=None,documents=None,question='alpha'):
    return SearchRequest(businessId=business,question=question,
        examples=[{'intentId':'3','question':'alpha'}] if examples is None else examples,
        allowedDocumentIds=[] if documents is None else documents)

class SearchContractTests(unittest.TestCase):
    def make(self):
        encoder=Encoder()
        return AskSearch(SimpleNamespace(encoder=encoder,database_url='private-not-logged')),encoder

    def test_cold_search_recovers_without_prepare_or_knowledge_db_read(self):
        search,encoder=self.make()
        with patch('ask_lab.ask_search_api.psycopg.connect') as connect:
            result=search(request())
        self.assertEqual(result['intents'],[{'intentId':'3','score':1.}])
        self.assertEqual(result['passages'],[])
        self.assertEqual(len(encoder.calls),2)
        connect.assert_not_called()

    def test_restart_rebuilds_current_request_only(self):
        original,_=self.make();original.prepare(PrepareRequest(businessId='1',examples=[{'intentId':'4','question':'beta'}]))
        restarted,encoder=self.make()
        self.assertEqual(restarted(request())['intents'][0]['intentId'],'3')
        self.assertEqual(encoder.calls[0],['query: alpha'])

    def test_failed_rebuild_does_not_become_empty_result(self):
        search,_=self.make();search.indexer.encoder=Mock()
        search.indexer.encoder.encode.side_effect=RuntimeError('model failed')
        with self.assertRaises(RuntimeError):search(request())
        self.assertEqual(len(search.cache),0)

    def test_empty_snapshot_and_empty_scope_need_no_encoder(self):
        class Broken:
            @property
            def encoder(self):raise RuntimeError('not needed for no inputs')
        search=AskSearch(Broken())
        expected=hashlib.sha256(b'[]').hexdigest()
        self.assertEqual(search.prepare(PrepareRequest(businessId='1',examples=[])),{'contentVersion':expected})
        result=search(request(examples=[]))
        self.assertEqual(result['intents'],[]);self.assertEqual(result['passages'],[])
        self.assertEqual(result['contentVersion'],expected)

    def test_other_business_cannot_reuse_prepared_cache(self):
        search,encoder=self.make()
        rows=[{'intentId':'3','question':'alpha'}]
        search.prepare(PrepareRequest(businessId='1',examples=rows))
        search(request(business='2'))
        self.assertEqual(sum(t==['query: alpha'] for t in encoder.calls),3)
        self.assertEqual({key[0] for key in search.cache},{'1','2'})

    def test_rolled_back_preparation_never_supplies_current_query(self):
        search,_=self.make()
        old=[{'intentId':'3','question':'alpha'},{'intentId':'4','question':'beta'}]
        uncommitted=[{'intentId':'3','question':'beta'},{'intentId':'4','question':'alpha'}]
        search.prepare(PrepareRequest(businessId='1',examples=uncommitted))
        result=search(request(examples=old))
        self.assertEqual(result['intents'],[{'intentId':'3','score':1.}])

    def test_no_positive_similarity_returns_empty_intents(self):
        search,_=self.make()
        result=search(request(question='beta'))
        self.assertEqual(result['intents'],[])

    def test_document_scope_rechecked_in_current_business(self):
        search,_=self.make()
        db=Mock();db.__enter__=Mock(return_value=db);db.__exit__=Mock(return_value=False)
        db.execute.return_value.fetchall.return_value=[(12,)]
        db.execute.return_value.fetchone.return_value=(None,None)
        with patch('ask_lab.ask_search_api.psycopg.connect',return_value=db),patch('ask_lab.ask_search_api.search_passages',return_value=[]) as passages:
            self.assertEqual(search(request(documents=['12','15']))['passages'],[])
        self.assertEqual(db.execute.call_args.args[1],(1,[12,15]))
        self.assertEqual(passages.call_args.args[2],[12])

    def test_db_failure_is_not_empty_passages(self):
        search,_=self.make()
        with patch('ask_lab.ask_search_api.psycopg.connect',side_effect=RuntimeError('DB failed')):
            with self.assertRaises(RuntimeError):search(request(documents=['12']))

    def test_scope_ids_reject_wrong_type_and_out_of_range(self):
        for document in ['0','-1','9223372036854775808','x',12]:
            with self.subTest(document=document),self.assertRaises(ValidationError):request(documents=[document])

    def test_unicode_snapshot_hash_is_canonical(self):
        search,_=self.make()
        rows=[{'intentId':'3','question':'눈사람 ☃와 "인용"\\경로\n다음\x1b'}]
        result=search.prepare(PrepareRequest(businessId='1',examples=rows))
        self.assertEqual(result['contentVersion'],hashlib.sha256(json.dumps(rows,sort_keys=True,ensure_ascii=False).encode()).hexdigest())

    def test_snapshot_cache_is_bounded(self):
        search,_=self.make()
        for business in range(1,12):search(request(business=str(business)))
        self.assertEqual(len(search.cache),8)

if __name__=='__main__':unittest.main()
