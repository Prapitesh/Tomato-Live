"""Disposable DB only. PGHOST, PGDATABASE, PGUSER and PGPORT must match the API."""
import subprocess, time
from concurrent.futures import ThreadPoolExecutor
from test import call

def sql(statement):
    return subprocess.check_output(['psql','-XAt','-v','ON_ERROR_STOP=1','-c',statement],text=True).strip()

a=call('/api/eval/actors',data=dict(riders=2,customers=1,restaurants=1,
       near=dict(lat=19.0,lng=72.0),rider_capacity=1))
r,other=a['riders']
c,s=a['customers'][0]['id'],a['restaurants'][0]['id']
rid=r['id']
rp='/api/riders/'+rid
call('/api/riders/'+other['id']+'/location',other,dict(lat=19.01,lng=72.0))
# Force two pending offers for one slot to test acceptance independently of ranking.
def fixture(key):
    return sql(f"""
        with o as (insert into orders(customer_id,restaurant_id,idem_key,total,paid,status)
          values('{c}','{s}','{key}',250,true,'READY') returning id),
        p as (insert into payments(event_id,order_id,amount)
          select 'race-'||id::text,id,250 from o),
        j as (insert into dispatch_jobs(order_id,run_at) select id,now()+interval '30 seconds' from o)
        insert into offers(order_id,rider_id) select id,'{rid}' from o returning id
        """).splitlines()[0]

offers=[fixture('one'),fixture('two')]
with ThreadPoolExecutor(2) as pool:
    results=list(pool.map(lambda f:call(rp+'/offers/'+f+'/accept',r,{},codes=(200,409)),offers))
assert sum(isinstance(x,dict) for x in results)==1,results
assert sql(f"select count(*) from orders where rider_id='{rid}'")=='1'
loser=offers[next(i for i,x in enumerate(results) if isinstance(x,str))]
sql(f"""update offers set expires_at=now()-interval '1 second' where id='{loser}';
    update dispatch_jobs set run_at=now() where order_id=(select order_id from offers where id='{loser}')""")
call(rp+'/offers/'+loser+'/accept',r,{},codes=(409,))
for _ in range(40):
    replacement=call('/api/riders/'+other['id']+'/offers',other)['offers']
    if replacement:
        break
    time.sleep(.25)
assert replacement, "Expired offer was not reassigned within ten seconds"
winner = results[next(i for i,x in enumerate(results) if isinstance(x,dict))]
reassigned = call('/api/riders/'+other['id']+'/offers/'+replacement[0]['offer_id']+'/accept',other,{})
for rider,assignment in ((r,winner),(other,reassigned)):
    for state in ('PICKED_UP','DELIVERED'):
        call('/api/orders/'+assignment['order_id']+'/status',rider,dict(status=state))
print('PASS: two distinct offers, one remaining slot, late acceptance rejected and reassigned')
