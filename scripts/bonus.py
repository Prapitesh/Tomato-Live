"""Exercise the three bonuses with synthetic data in an idle test environment.

Set BASE_URL and WEBHOOK_SECRET locally. Only use an evaluation service.
"""
import hmac
import json
import os
import time
import urllib.error
import urllib.request
import uuid
from concurrent.futures import ThreadPoolExecutor

base = os.getenv("BASE_URL", "http://127.0.0.1:8080").rstrip("/")
from test import require_webhook_secret

secret = require_webhook_secret().encode()
shop = {"lat": 17.32, "lng": 78.55}


def call(path, actor=None, payload=None, headers=None, expected=(200,)):
    h = {"Content-Type": "application/json", **(headers or {})}
    if actor:
        h["Authorization"] = "Bearer " + actor["token"]
    raw = None if payload is None else json.dumps(payload).encode()
    req = urllib.request.Request(base + "/api/" + path, raw, h)
    try:
        with urllib.request.urlopen(req, timeout=40) as response:
            status, body = response.status, json.load(response)
    except urllib.error.HTTPError as exc:
        status = exc.code
        if status == 429:
            assert 0 < int(exc.headers["Retry-After"]) <= 20
        body = {"status": status}
    assert status in expected, (path, status)
    return body


def actors(pos, riders=0, restaurants=0, customers=1):
    return call("eval/actors", payload=dict(near=pos, riders=riders, restaurants=restaurants,
                                             customers=customers, rider_capacity=2))


def change(oid, actor, state):
    result = call(f"orders/{oid}/status", actor, {"status": state})
    assert result["status"] == state


def prepare(customer, restaurant):
    order = call("orders", customer, {"restaurant_id": restaurant["id"], "total": 250},
                 {"Idempotency-Key": str(uuid.uuid4())})
    oid = order["id"]
    event = dict(id=str(uuid.uuid4()), type="payment.succeeded", data=dict(order_id=oid, amount=250))
    timestamp = str(int(time.time()))
    signature = hmac.digest(secret, (timestamp + "." + json.dumps(event)).encode(), "sha256").hex()
    call("payments/webhook", payload=event, headers={"X-Signature": f"t={timestamp},v1={signature}"})
    change(oid, restaurant, "ACCEPTED")
    return oid


def dispatch(pool):
    fixture = actors(shop, riders=1, restaurants=1)
    restaurant, rider = fixture["restaurants"][0], fixture["riders"][0]
    customers = [fixture["customers"][0]] + list(pool.map(
        lambda lat: actors(dict(lat=lat, lng=shop["lng"]))["customers"][0], [17.323, 17.326]))
    ids = list(pool.map(lambda c: prepare(c, restaurant), customers))
    rp = "riders/" + rider["id"]
    distant = dict(lat=17.375, lng=shop["lng"])
    call(rp + "/location", rider, distant)
    list(pool.map(lambda oid: change(oid, restaurant, "READY"), ids[:2]))
    time.sleep(1)
    assert not call(rp + "/offers", rider)["offers"]
    call(rp + "/location", rider, distant)
    change(ids[2], restaurant, "READY")

    def collect(count):
        for _ in range(12):
            inbox = call(rp + "/offers", rider)["offers"]
            if len(inbox) == count:
                assert all(o["order_id"] in ids for o in inbox)
                list(pool.map(lambda o: call(rp + "/offers/" + o["offer_id"] + "/accept", rider, {}), inbox))
                return [o["order_id"] for o in inbox]
            time.sleep(.3)
        raise AssertionError("Pending offers did not arrive")

    time.sleep(2.2)
    pair = collect(2)
    print("PASS: third waiting order extended search to rider 6.1 km away", flush=True)
    call(rp + "/location", rider, shop)
    routes = call(rp + "/route", rider)
    assert len(routes) == 1 and routes[0]["batched"]
    stops = routes[0]["stops"]
    assert [s["type"] for s in stops] == ["PICKUP", "DROP_OFF", "DROP_OFF"]
    assert set(stops[0]["order_ids"]) == set(pair)
    assert [s["order_ids"][0] for s in stops[1:]] == sorted(pair, key=ids.index)
    call(rp + "/route", customers[0], expected=(403,))
    print("PASS: shared pickup, nearest drop first and route ownership", flush=True)
    for state in ("PICKED_UP", "DELIVERED"):
        list(pool.map(lambda oid: change(oid, rider, state), pair))
    call(rp + "/location", rider, shop)
    last = collect(1)[0]
    assert last not in pair
    change(last, rider, "PICKED_UP")
    change(last, rider, "DELIVERED")
    assert call(rp + "/route", rider) == []
    print("PASS: all three deliveries complete, route cleared", flush=True)


def rate_limit(pool):
    pos = dict(lat=18.1, lng=78.2)
    riders = actors(pos, riders=2, customers=0)["riders"]

    def ping(r):
        return call("riders/" + r["id"] + "/location", r, pos, expected=(200, 429))

    replies = list(pool.map(ping, [riders[0]] * 8))
    assert sum(r.get("status") == 429 for r in replies) == 2
    assert ping(riders[1])["online"]
    print("PASS: six pings allowed, two limited with Retry-After, other rider unaffected", flush=True)


if __name__ == "__main__":
    with ThreadPoolExecutor(8) as executor:
        rate_limit(executor)
        dispatch(executor)
