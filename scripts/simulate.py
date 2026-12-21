"""Use a fresh test DB. python scripts/simulate.py [order count]"""
import sys,time,threading,math
from concurrent.futures import ThreadPoolExecutor
from test import call,pay

n=int(sys.argv[1]) if len(sys.argv)>1 else 200
a=call('/api/eval/actors',data=dict(riders=100,customers=10,restaurants=1,
       near=dict(lat=17.42,lng=78.47),rider_capacity=2))
s=a['restaurants'][0]
start=time.monotonic()
stop=threading.Event()

def ping(i):
    r=a['riders'][i]
    angle=i+time.monotonic()/10
    call('/api/riders/'+r['id']+'/location',r,
         dict(lat=17.42+.002*math.sin(angle),lng=78.47+.002*math.cos(angle)))

def move():
    with ThreadPoolExecutor(8) as pool:
        while not stop.is_set():
            tick=time.monotonic()
            list(pool.map(ping,range(100)))
            stop.wait(max(0,5+tick-time.monotonic()))

def place(i):
    time.sleep(max(0,start+i*0.04-time.monotonic()))
    c=a['customers'][i%10]
    oid=call('/api/orders',c,dict(restaurant_id=s['id'],total=250),{'Idempotency-Key':str(i)})['id']
    pay(oid)
    for status in ['ACCEPTED','READY']:
        call('/api/orders/'+oid+'/status',s,dict(status=status))
    return oid

def deliver(r):
    rp='/api/riders/'+r['id']+'/offers'
    batch=call(rp,r)['offers']
    assert len(batch)<=2
    for f in batch:
        call(rp+'/'+f['offer_id']+'/accept',r,{})
    for f in batch:
        for status in ['PICKED_UP','DELIVERED']:
            call('/api/orders/'+f['order_id']+'/status',r,dict(status=status))
    return [f['order_id'] for f in batch]

with ThreadPoolExecutor(1) as mover,ThreadPoolExecutor(12) as pool:
    task=mover.submit(move)
    try:
        expected=set(pool.map(place,range(n)))
        assert len(expected)==n
        done=set()
        while done!=expected and time.monotonic()-start<120:
            time.sleep(.15)
            for batch in pool.map(deliver,a['riders']):
                for oid in batch:
                    assert oid in expected and oid not in done
                    done.add(oid)
            print(len(done),'delivered in',round(time.monotonic()-start,1),'s',flush=True)
        assert done==expected
        assert time.monotonic()-start <= 120, "Delivery deadline exceeded"
    finally:
        stop.set()
        task.result()
