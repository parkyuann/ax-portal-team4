"""Demo-auth end-to-end Spring ASK timing. Does not measure operating Mac unless run there.

Each timed request creates an ordinary question log in the selected test business.
Authentication is outside timing; no tokens, email, question text or log IDs are emitted.
"""
import argparse,concurrent.futures,hashlib,http.cookiejar,json,math,platform,statistics,threading,time,urllib.request,urllib.error

def main():
    p=argparse.ArgumentParser();p.add_argument('--base-url',required=True);p.add_argument('--business-id',required=True)
    p.add_argument('--email',required=True);p.add_argument('--name',required=True);p.add_argument('--question',required=True)
    p.add_argument('--requests',type=int,default=20);p.add_argument('--concurrency',type=int,default=1);args=p.parse_args()
    if not 1<=args.requests<=500 or not 1<=args.concurrency<=8:p.error('requests 1..500, concurrency 1..8')
    base=args.base_url.rstrip('/');local=threading.local();clients=[]
    def initialize():
        client=urllib.request.build_opener(urllib.request.ProxyHandler({}),urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
        def read(path,payload=None,token=None):
            request=urllib.request.Request(base+path,data=None if payload is None else json.dumps(payload).encode(),headers={'Content-Type':'application/json',**({'X-CSRF-Token':token} if token else {})})
            with client.open(request,timeout=40) as response:return json.load(response)
        token=read('/api/auth/config')['csrfToken'];read('/api/auth/login',dict(email=args.email,name=args.name),token);token=read('/api/auth/config')['csrfToken']
        local.client=client;local.token=token
    def sample(number):
        request=urllib.request.Request(base+'/api/ask',data=json.dumps(dict(businessId=args.business_id,question=args.question)).encode(),headers={'Content-Type':'application/json','X-CSRF-Token':local.token})
        start=time.perf_counter()
        try:
            with local.client.open(request,timeout=40) as response:result=json.load(response);return dict(sample=number,ms=(time.perf_counter()-start)*1000,http=response.status,resultType=result['resultType'])
        except urllib.error.HTTPError as failure:return dict(sample=number,ms=(time.perf_counter()-start)*1000,http=failure.code,resultType='ERROR')
        except Exception as failure:return dict(sample=number,ms=(time.perf_counter()-start)*1000,http=None,resultType='ERROR',errorType=type(failure).__name__)
    with concurrent.futures.ThreadPoolExecutor(max_workers=args.concurrency,initializer=initialize) as pool:rows=list(pool.map(sample,range(1,args.requests+1)))
    values=sorted(r['ms'] for r in rows)
    print(json.dumps(dict(scope='authenticated HTTP request to Spring final response, local development unless measured on operating hardware',platform=platform.platform(),questionSha256=hashlib.sha256(args.question.encode()).hexdigest(),requests=len(rows),concurrency=args.concurrency,p50Ms=statistics.median(values),p95Ms=values[math.ceil(.95*len(values))-1],maxMs=max(values),errors=sum(r['http']!=200 for r in rows),within1000Ms=sum(r['http']==200 and r['ms']<=1000 for r in rows),rows=rows),indent=2))
if __name__=='__main__':main()
