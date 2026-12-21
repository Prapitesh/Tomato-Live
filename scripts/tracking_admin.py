"""Disposable PostgreSQL only; requires local admin bootstrap enabled for this test."""
import json
import os
import subprocess
import time
import urllib.request
import uuid

from test import base, call, pay

near = {"lat": 17.4, "lng": 78.5}
actors = call("/api/eval/actors", data=dict(
    riders=1, customers=2, restaurants=1, near=near, rider_capacity=1))
rider = actors["riders"][0]
restaurant = actors["restaurants"][0]
customer, stranger = actors["customers"]
rp = "/api/riders/" + rider["id"]
order = call("/api/orders", customer, dict(restaurant_id=restaurant["id"], total=250),
             {"Idempotency-Key": str(uuid.uuid4())})
oid = order["id"]
op = "/api/orders/" + oid

# The bootstrap is enabled only on the isolated test server.
bootstrap = "/api/admin/bootstrap"
call(bootstrap, data={}, headers={"X-Admin-Bootstrap-Key": "invalid"}, codes=(401,))
key = os.environ["ADMIN_BOOTSTRAP_SECRET"]
admin = call(bootstrap, data={}, headers={"X-Admin-Bootstrap-Key": key})
call(bootstrap, data={}, headers={"X-Admin-Bootstrap-Key": key}, codes=(409,))
assert call(op, admin)["id"] == oid
call(op, stranger, codes=(403,))
print("PASS: admin bootstrap key, singleton and authorized order inspection", flush=True)

pay(oid)
call(rp + "/location", rider, near)
# Simulate a silent rider by aging only our test fixture, not the whole table.
subprocess.run(["psql", "-X", "-v", "ON_ERROR_STOP=1", "-c",
                f"update rider_locations set seen_at=now()-interval '61 seconds' where rider_id='{rider['id']}'"],
               check=True, capture_output=True)
for status in ["ACCEPTED", "READY"]:
    call(op + "/status", restaurant, dict(status=status))
time.sleep(2.5)
assert not call(rp + "/offers", rider)["offers"]
call(rp + "/location", rider, near)
for _ in range(40):
    offers = call(rp + "/offers", rider)["offers"]
    if offers:
        break
    time.sleep(.25)
assert len(offers) == 1 and offers[0]["order_id"] == oid
call(rp + "/offers/" + offers[0]["offer_id"] + "/accept", rider, {})
print("PASS: 61-second silent rider excluded; fresh ping restores dispatch eligibility", flush=True)

req = urllib.request.Request(base + op + "/track", headers={
    "Authorization": "Bearer " + customer["token"], "Accept": "text/event-stream"})
with urllib.request.urlopen(req, timeout=12) as stream:
    def next_event():
        return json.loads(next(line[5:] for line in stream if line.startswith(b"data:")))

    initial = next_event()
    assert initial["rider_id"] == rider["id"] and initial["online"]
    assert initial["eta_minutes"] is not None
    moved = dict(lat=near["lat"] + .02, lng=near["lng"])
    call(rp + "/location", rider, moved)
    for _ in range(5):
        follow = next_event()
        if follow["lat"] == moved["lat"]:
            break
    assert follow["lat"] == moved["lat"] and follow["eta_minutes"] > initial["eta_minutes"]
    subprocess.run(["psql", "-X", "-v", "ON_ERROR_STOP=1", "-c",
                    f"update rider_locations set seen_at=now()-interval '61 seconds' where rider_id='{rider['id']}'"],
                   check=True, capture_output=True)
    for _ in range(5):
        stale = next_event()
        if stale["online"] is False:
            break
    assert stale["online"] is False and stale["eta_minutes"] is None
    print("PASS: same SSE connection reports movement, changing ETA and offline/null ETA", flush=True)
    call(rp + "/location", rider, near)
    for status in ["PICKED_UP", "DELIVERED"]:
        call(op + "/status", rider, dict(status=status))
    for _ in range(5):
        delivered = next_event()
        if delivered["status"] == "DELIVERED":
            break
    assert delivered["status"] == "DELIVERED" and delivered["eta_minutes"] == 0
print("PASS: delivered status and zero ETA", flush=True)
