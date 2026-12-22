"""Run on an isolated database with EVAL_ENABLED=true and WEBHOOK_SECRET set."""
import os, time, uuid, hmac, json, urllib.request, urllib.error
import threading, urllib.parse, random
from http import client as http_client
from concurrent.futures import ThreadPoolExecutor

base = os.getenv('BASE_URL','http://127.0.0.1:8080').rstrip('/')
http = urllib.request.build_opener(urllib.request.ProxyHandler({}))
origin = urllib.parse.urlsplit(base)
connections = threading.local()


def request_json(path, raw, headers, timeout):
    # Reuse one HTTP/1.1 connection per worker thread. Signed bodies are sent unchanged.
    method = 'GET' if raw is None else 'POST'
    for attempt in range(2):
        conn = getattr(connections, 'conn', None)
        if conn is None:
            cls = http_client.HTTPSConnection if origin.scheme == 'https' else http_client.HTTPConnection
            conn = connections.conn = cls(origin.hostname, origin.port, timeout=timeout)
        conn.timeout = timeout
        if conn.sock is not None:
            conn.sock.settimeout(timeout)
        try:
            conn.request(method, origin.path.rstrip('/') + path, body=raw, headers=headers)
            response = conn.getresponse()
            body = response.read()
            code = response.status
            if response.will_close:
                conn.close()
                connections.conn = None
            return code, json.loads(body) if code < 400 else body.decode()
        except (OSError, http_client.HTTPException):
            conn.close()
            connections.conn = None
            # A POST may already have committed; only retry harmless reads.
            if method != 'GET' or attempt == 1:
                raise

def call(path, actor=None, data=None, headers=None, codes=(200,)):
    headers = dict(headers or {})
    if actor:
        headers['Authorization']='Bearer '+actor['token']
    headers['Content-Type']='application/json'
    raw = json.dumps(data).encode() if data is not None else None
    if path.endswith('/track'):
        try:
            with http.open(urllib.request.Request(base+path,raw,headers),timeout=10) as r:
                return json.loads(next(line[5:] for line in r if line.startswith(b'data:')))
        except urllib.error.HTTPError as e:
            code, result = e.code,e.read().decode()
    else:
        timeout = 120 if path.endswith("/support/ask") else 60 if path == "/api/eval/actors" else 10
        code, result = request_json(path, raw, headers, timeout)
    assert code in codes,(path,code,result)
    return result

def require_webhook_secret():
    value = os.getenv('WEBHOOK_SECRET')
    if not value or not value.strip():
        raise SystemExit('Missing WEBHOOK_SECRET. Configure the mock evaluation signing value before running this test.')
    return value


def pay(order, bad=False, codes=(200,)):
    event={'id':order,'type':'payment.succeeded','data':{'order_id':order,'amount':250}}
    t=str(int(time.time()))
    key=b'bad' if bad else require_webhook_secret().encode()
    sig=hmac.digest(key,(t+'.'+json.dumps(event)).encode(),'sha256').hex()
    return call('/api/payments/webhook',data=event,headers={'X-Signature':f't={t},v1={sig}'},codes=codes)

if __name__=='__main__':
    require_webhook_secret()
    # A unique synthetic zone prevents old unfinished orders from claiming this rider.
    rng=random.SystemRandom()
    near=dict(lat=rng.uniform(10,30),lng=rng.uniform(73,87))
    actors=call('/api/eval/actors',data=dict(riders=1,restaurants=1,customers=2,near=near,rider_capacity=1))
    r,s,c=actors['riders'][0],actors['restaurants'][0],actors['customers'][0]
    rp='/api/riders/'+r['id']
    call(rp+'/location',r,near)
    def create(k):
        return call('/api/orders',c,dict(restaurant_id=s['id'],total=250),{'Idempotency-Key':k})['id']
    with ThreadPoolExecutor(8) as pool:
        ids=list(pool.map(create,[str(uuid.uuid4())]*8))
        assert len(set(ids))==1
        oid=ids[0]
        p='/api/orders/'+oid
        call(p,actors['customers'][1],codes=(403,))
        call(p+'/status',s,dict(status='ACCEPTED'),codes=(409,))
        pay(oid,True,(401,))
        payments=list(pool.map(lambda _:pay(oid,codes=(200,409)),range(8)))
        assert sum(isinstance(x,dict) for x in payments)==1,payments
        pay(oid,codes=(409,))
        for status in ['ACCEPTED','READY']:
            transitions=list(pool.map(lambda _:call(p+'/status',s,dict(status=status),
                                                   codes=(200,409)),range(8)))
            assert sum(isinstance(x,dict) for x in transitions)==1,transitions
        for _ in range(40):
            offers=call(rp+'/offers',r)['offers']
            if offers: break
            time.sleep(.2)
        assert len(offers)==1 and offers[0]['order_id']==oid,offers
        accept=rp+'/offers/'+offers[0]['offer_id']+'/accept'
        results=list(pool.map(lambda _:call(accept,r,{},codes=(200,409)),range(8)))
        assert sum(isinstance(x,dict) for x in results)==1,results
        assert call(p+'/track',c)['rider_id']==r['id']
        assert call('/api/support/ask',c,dict(order_id=oid,question='Why is it late?'))['facts']['status']=='READY'
        for status in ['PICKED_UP','DELIVERED']:
            call(p+'/status',r,dict(status=status))
        print('PASS: 8 duplicate creates, ownership, payment gate, signature, 8 competing payments, replay, 8 competing state changes, async offer, 8 accepts, SSE, support, delivery')
