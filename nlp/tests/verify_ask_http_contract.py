"""HTTP adapter checks with a fake encoder/DB, requiring runtime deps but no model.

Manual check with runtime dependencies: PYTHONPATH=. python tests/verify_ask_http_contract.py
Intentionally excluded from standard-library unittest discovery in CI.
These are transport/error-contract tests, not answer quality or actual E5 measurements.
"""
import http.client
import json
import socket
import threading
import time
import unittest
from types import SimpleNamespace
from unittest.mock import patch
import numpy as np
import uvicorn
from ask_lab.ask_search_api import AskSearch
from ask_lab.index_api import create_app

class Encoder:
    def __init__(self):self.fail=False;self.calls=0
    def encode(self,texts,**kwargs):
        self.calls+=1
        if self.fail:raise RuntimeError('private model error must not be returned')
        return np.asarray([[1.,0.] for _ in texts])

class AskHttpContractTests(unittest.TestCase):
    def setUp(self):
        self.encoder=Encoder()
        indexer=SimpleNamespace(encoder=self.encoder,database_url='unused')
        self.search=AskSearch(indexer)
        sock=socket.socket();sock.bind(('127.0.0.1',0));self.port=sock.getsockname()[1];sock.close()
        self.server=uvicorn.Server(uvicorn.Config(create_app(indexer,self.search),host='127.0.0.1',port=self.port,log_level='critical',access_log=False))
        self.thread=threading.Thread(target=self.server.run,daemon=True);self.thread.start()
        deadline=time.monotonic()+10
        while not self.server.started and time.monotonic()<deadline:time.sleep(.02)
        self.assertTrue(self.server.started)
    def tearDown(self):
        self.server.should_exit=True;self.thread.join(10)
    def post(self,path,body):
        connection=http.client.HTTPConnection('127.0.0.1',self.port,timeout=5)
        connection.request('POST',path,json.dumps(body).encode(),{'Content-Type':'application/json'})
        response=connection.getresponse();result=(response.status,json.loads(response.read()));connection.close();return result
    def request(self,documents=None,question='출장 경비 계약 검수'):
        return dict(businessId='1',question=question,examples=[dict(intentId='3',question='예시')],allowedDocumentIds=documents or [])
    def test_cold_search_succeeds_without_a_prepare_call(self):
        status,result=self.post('/internal/ask/search',self.request())
        self.assertEqual(status,200);self.assertEqual(result['intents'],[dict(intentId='3',score=1.)])
        self.assertEqual(result['passages'],[]);self.assertEqual(self.encoder.calls,2)
    def test_regeneration_failure_is_503_not_successful_empty_result(self):
        self.encoder.fail=True
        status,result=self.post('/internal/ask/search',self.request())
        self.assertEqual((status,result),(503,dict(detail='SEARCH_UNAVAILABLE')))
    def test_db_failure_is_503_not_empty_passages(self):
        with patch('ask_lab.ask_search_api.psycopg.connect',side_effect=RuntimeError('private DB details')):
            status,result=self.post('/internal/ask/search',self.request(['12']))
        self.assertEqual((status,result),(503,dict(detail='SEARCH_UNAVAILABLE')))
    def test_privacy_422_precedes_encoding_or_database_calls(self):
        status,result=self.post('/internal/ask/search',self.request(question='연락처 010-1234-5678'))
        self.assertEqual((status,result),(422,dict(detail='PERSONAL_DATA_DETECTED')))
        self.assertEqual(self.encoder.calls,0)
    def test_empty_prepare_is_success_even_when_no_embedding_can_be_generated(self):
        self.encoder.fail=True
        status,result=self.post('/internal/ask/prepare',dict(businessId='1',examples=[]))
        self.assertEqual(status,200);self.assertRegex(result['contentVersion'],r'^[0-9a-f]{64}$')
        self.assertEqual(self.encoder.calls,0)
    def test_invalid_scope_and_extra_qa_metadata_are_rejected(self):
        wrong=self.request(['9223372036854775808'])
        self.assertEqual(self.post('/internal/ask/search',wrong)[0],422)
        wrong=self.request();wrong['examples'][0]['answer']='metadata belongs in Spring'
        self.assertEqual(self.post('/internal/ask/search',wrong)[0],422)
        self.assertEqual(self.encoder.calls,0)

if __name__=='__main__':unittest.main(verbosity=2)
