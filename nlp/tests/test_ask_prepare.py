import unittest
from unittest.mock import patch
try:
    import numpy as np
    from ask_lab.ask_search_api import AskSearch,PrepareRequest,SearchRequest
except ModuleNotFoundError as error:
    if error.name not in {'numpy','pydantic','psycopg'}: raise
    raise unittest.SkipTest('Optional search tests: install requirements-search-tests.txt') from None

class Encoder:
    def encode(self,texts,**kwargs):
        return np.asarray([[1.0,0.0] if 'alpha' in text else [0.0,1.0] for text in texts])
class FakeIndexer:
    encoder=Encoder()
    database_url='unused'
class EmptyCursor:
    def fetchall(self):return []
    def fetchone(self):return (None,None)
class EmptyDb:
    def __enter__(self):return self
    def __exit__(self,*args):pass
    def execute(self,*args):return EmptyCursor()

class PrepareTests(unittest.TestCase):
    def test_prepared_rolled_back_catalog_is_not_published_to_other_snapshot(self):
        search=AskSearch(FakeIndexer())
        a=[{'intentId':'1','question':'alpha'},{'intentId':'2','question':'beta'}]
        b=[{'intentId':'1','question':'beta'},{'intentId':'2','question':'alpha'}]
        first=search.prepare(PrepareRequest(businessId='1',examples=a))
        with patch('ask_lab.ask_search_api.psycopg.connect',return_value=EmptyDb()):
            result=search(SearchRequest(businessId='1',question='alpha',examples=b,allowedDocumentIds=[]))
        self.assertEqual(result['intents'][0]['intentId'],'2')
        self.assertNotEqual(first['contentVersion'],result['contentVersion'])

    def test_no_model_is_not_a_successful_preparation(self):
        class Broken:
            @property
            def encoder(self):raise RuntimeError('model unavailable')
        with self.assertRaises(RuntimeError):
            AskSearch(Broken()).prepare(PrepareRequest(businessId='1',examples=[{'intentId':'3','question':'alpha'}]))

    def test_repeated_same_snapshot_reuses_vectors(self):
        class Counted(Encoder):
            calls=0
            def encode(self,*args,**kwargs):
                self.calls+=1
                return super().encode(*args,**kwargs)
        indexer=FakeIndexer();indexer.encoder=Counted();search=AskSearch(indexer)
        request=PrepareRequest(businessId='1',examples=[{'intentId':'1','question':'alpha'}])
        self.assertEqual(search.prepare(request),search.prepare(request))
        self.assertEqual(indexer.encoder.calls,1)

if __name__=='__main__':unittest.main()
