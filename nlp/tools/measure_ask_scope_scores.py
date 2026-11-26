"""Measure synthetic development probes through a running NLP HTTP service.

This is a diagnostic, not a protected evaluation or an automatic threshold tuner.
It reads the selected business snapshot and never writes knowledge or question logs.
Run inside the NLP container with the existing local model and PG* environment.
"""
import argparse
import json
import os
import urllib.request
from pathlib import Path


def load_probes(path):
    probes=json.loads(Path(path).read_text(encoding="utf-8"))
    if not isinstance(probes,list) or not probes:
        raise ValueError("Input must be a nonempty JSON array")
    for row in probes:
        if not isinstance(row,dict) or set(row)!={"group","expectedIntentKey","question"}:
            raise ValueError("Invalid probe fields")
        if row["group"] not in {"supported","unsupported"} or not isinstance(row["question"],str) or not row["question"].strip():
            raise ValueError("Invalid probe group or question")
        key=row["expectedIntentKey"]
        if (row["group"]=="supported" and (not isinstance(key,str) or not key)) or (row["group"]=="unsupported" and key is not None):
            raise ValueError("Invalid expectedIntentKey")
    return probes


def main():
    parser=argparse.ArgumentParser();parser.add_argument('--business-id',type=int,required=True)
    parser.add_argument('--input',required=True,help='JSON diagnostic probes')
    args=parser.parse_args()
    if args.business_id<=0:parser.error('--business-id must be positive')
    probes=load_probes(args.input)
    import psycopg
    with psycopg.connect(host=os.environ['PGHOST'],dbname=os.environ['PGDATABASE'],user=os.environ['PGUSER'],password=os.environ['PGPASSWORD']) as db:
        examples=[dict(intentId=str(i),question=q) for i,q in db.execute('''
            SELECT i.id,e.question FROM intents i JOIN intent_examples e ON e.intent_id=i.id
            WHERE i.business_id=%s AND i.active AND e.active ORDER BY i.id,e.id LIMIT 5001''',(args.business_id,))]
        allowed=[str(r[0]) for r in db.execute('''SELECT id FROM documents WHERE business_id=%s
            AND active AND source_type='FILE' AND file_removed_at IS NULL
            AND current_index_version_id IS NOT NULL ORDER BY id LIMIT 5001''',(args.business_id,))]
        labels={str(i):k.lower() for i,k in db.execute('SELECT id,intent_key FROM intents WHERE business_id=%s',(args.business_id,))}
    if len(examples)>5000 or len(allowed)>5000:
        raise ValueError('Search scope exceeds API limits')
    unknown=sorted({p['expectedIntentKey'] for p in probes if p['expectedIntentKey'] is not None}-set(labels.values()))
    if unknown:
        raise ValueError('Input intent keys absent from the selected business: '+', '.join(unknown))
    rows=[];version=None;model=None
    for probe in probes:
        group,expected,question=probe['group'],probe['expectedIntentKey'],probe['question']
        payload=dict(businessId=str(args.business_id),question=question,examples=examples,allowedDocumentIds=allowed)
        request=urllib.request.Request('http://127.0.0.1:8000/internal/ask/search',json.dumps(payload).encode(),{'Content-Type':'application/json'})
        with urllib.request.urlopen(request,timeout=60) as response: result=json.load(response)
        if version is None:version=result['contentVersion'];model=result['modelVersion']
        if version!=result['contentVersion'] or model!=result['modelVersion']:
            raise ValueError('Search snapshot or model changed during measurement')
        rows.append(dict(group=group,expectedIntentKey=expected,question=question,
            intents=[dict(key=labels[h['intentId']],score=h['score']) for h in result['intents']],
            passageScores=[h['score'] for h in result['passages']]))
    sweep=[]
    for threshold in (0,.4,.8,.85,.87,.9,.95):
        supported=[r for r in rows if r['group']=='supported'];unsupported=[r for r in rows if r['group']=='unsupported']
        present=lambda r:any(h['score']>=threshold for h in r['intents']) or any(s>=threshold for s in r['passageScores'])
        sweep.append(dict(threshold=threshold,supportedAnyResult=sum(present(r) for r in supported),
            supportedExpectedTop3=sum(any(h['key']==r['expectedIntentKey'] and h['score']>=threshold for h in r['intents']) for r in supported),
            unsupportedEmpty=sum(not present(r) for r in unsupported)))
    print(json.dumps(dict(kind='synthetic-development-diagnostic',supported=sum(p['group']=='supported' for p in probes),unsupported=sum(p['group']=='unsupported' for p in probes),
        examples=len(examples),allowedDocuments=len(allowed),modelVersion=model,contentVersion=version,
        rows=rows,thresholdSweep=sweep,limitations='Diagnostic input labels are supplied by the caller; not automatically reviewed Gold, final-answer accuracy, production calibration or measured Spring NO_ANSWER.'),ensure_ascii=False,indent=2))

if __name__=='__main__':main()
