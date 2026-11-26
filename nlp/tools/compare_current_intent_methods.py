"""Read-only, previously seen regression comparison. Does not tune or publish knowledge.

Keyword = character bigram cosine; hybrid = equal reciprocal rank fusion (k=60)
of each method's Top-3. This tests intent retrieval, not final-answer correctness.
"""
import argparse,csv,hashlib,json,os,time,urllib.request,urllib.error
import psycopg
from ask_lab.baseline import features,rank

def main():
    parser=argparse.ArgumentParser();parser.add_argument('--csv',required=True);parser.add_argument('--business-id',required=True,type=int);args=parser.parse_args()
    with open(args.csv,'rb') as f:raw=f.read()
    with open(args.csv,encoding='utf-8-sig',newline='') as f:cases=list(csv.DictReader(f))
    with psycopg.connect(host=os.environ['PGHOST'],dbname=os.environ['PGDATABASE'],user=os.environ['PGUSER'],password=os.environ['PGPASSWORD']) as db:
        examples=[dict(intentId=str(i),question=q) for i,q in db.execute('SELECT i.id,e.question FROM intents i JOIN intent_examples e ON e.intent_id=i.id WHERE i.business_id=%s AND i.active AND e.active ORDER BY i.id,e.id',(args.business_id,))]
        labels={str(i):key.lower() for i,key in db.execute('SELECT id,intent_key FROM intents WHERE business_id=%s',(args.business_id,))}
        # Spring remains the authoritative permission scope. This diagnostic selects one administrator-owned fixture business.
        docs=[str(r[0]) for r in db.execute("SELECT id FROM documents WHERE business_id=%s AND active AND source_type='FILE' AND file_removed_at IS NULL AND current_index_version_id IS NOT NULL ORDER BY id",(args.business_id,))]
    index=[(labels[e['intentId']],features(e['question'])) for e in examples]
    rows=[];model=content=None
    for n,case in enumerate(cases,1):
        expected=case['expected_intent'];group='ordinary' if expected in set(labels.values()) else 'no_answer' if expected=='답 없음' else 'privacy'
        payload=dict(businessId=str(args.business_id),question=case['question'],examples=examples,allowedDocumentIds=docs)
        request=urllib.request.Request('http://127.0.0.1:8000/internal/ask/search',json.dumps(payload).encode(),{'Content-Type':'application/json'})
        start=time.perf_counter();warning=False;error=None;found=None
        try:
            with urllib.request.urlopen(request,timeout=35) as response:found=json.load(response)
        except urllib.error.HTTPError as failure:
            if failure.code==422:warning=True
            else:error='HTTP_'+str(failure.code)
        elapsed=(time.perf_counter()-start)*1000
        if found is not None:
            if model is None:model=found['modelVersion'];content=found['contentVersion']
            assert model==found['modelVersion'] and content==found['contentVersion'],'Snapshot changed during comparison'
        predictions={'keyword':[],'embedding':[],'hybrid':[]}
        if found is not None:
            predictions['keyword']=[r['intent_key'] for r in rank(case['question'],index)]
            predictions['embedding']=[labels[r['intentId']] for r in found['intents']]
            fused={}
            for method in ('keyword','embedding'):
                for position,key in enumerate(predictions[method],1):fused[key]=fused.get(key,0)+1/(60+position)
            predictions['hybrid']=[key for key,score in sorted(fused.items(),key=lambda x:(-x[1],x[0]))[:3]]
        rows.append(dict(caseId=f'E{n:03}',group=group,expected=expected,warning=warning,error=error,predictions=predictions,nlpHttpMs=elapsed))
    metrics={}
    for method in ('keyword','embedding','hybrid'):
        metrics[method]={}
        for group in ('ordinary','no_answer','privacy'):
            subset=[r for r in rows if r['group']==group]
            correct=sum(not r['error'] and (r['expected'] in r['predictions'][method] if group=='ordinary' else r['warning'] if group=='privacy' else not r['warning'] and not r['predictions'][method]) for r in subset)
            metrics[method][group]=dict(total=len(subset),correct=correct,rate=correct/len(subset) if subset else None,errors=sum(r['error'] is not None for r in subset))
    print(json.dumps(dict(scope='previously-seen protected regression, current DB examples, intent-only',sourceSha256=hashlib.sha256(raw).hexdigest(),modelVersion=model,contentVersion=content,examples=len(examples),documents=len(docs),hybrid='Top3+Top3 equal RRF, k=60, not tuned',metrics=metrics,rows=rows,decision='Diagnostic only; keep embedding and direct answers disabled pending human answer/source Gold. No threshold or knowledge changes.'),ensure_ascii=False,indent=2))
if __name__=='__main__':main()
