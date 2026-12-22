"""Verify order/payment concurrency and signed JSON parsing using synthetic actors."""
import hmac
import json
import threading
import time
import uuid
from concurrent.futures import ThreadPoolExecutor

from test import call, request_json, require_webhook_secret


def main():
    secret = require_webhook_secret().encode()
    run_id = str(uuid.uuid4())
    actors = call("/api/eval/actors", data=dict(
        riders=0, restaurants=2, customers=2,
        near=dict(lat=11.2, lng=82.3), rider_capacity=2))
    customer, other = actors["customers"]
    shop, alternate = actors["restaurants"]

    def create(key, who=customer, restaurant=shop, amount=250, code=200):
        headers = {} if key is None else {"Idempotency-Key": key}
        return call("/api/orders", who, dict(restaurant_id=restaurant["id"], total=amount),
                    headers, (code,))

    def race(n, fn):
        barrier = threading.Barrier(n)
        def invoke(i):
            barrier.wait(timeout=10)
            return fn(i)
        with ThreadPoolExecutor(n) as pool:
            return list(pool.map(invoke, range(n)))

    def paid(oid):
        return call("/api/orders/" + oid, customer)["paid"]

    def send(oid, event, amount=250, offset=0, tamper=False, suffix=b"", raw=None):
        if raw is None:
            raw = json.dumps(dict(id=event, type="payment.succeeded",
                                  data=dict(order_id=oid, amount=amount))).encode() + suffix
        stamp = str(int(time.time()) + offset)
        signature = hmac.digest(secret, stamp.encode() + b"." + raw, "sha256").hex()
        headers = {"Content-Type": "application/json",
                   "X-Signature": f"t={stamp},v1={signature}"}
        return request_json("/api/payments/webhook", raw + (b" " if tamper else b""),
                            headers, 20)[0]

    key = run_id + "-retry"
    ids = race(12, lambda _: create(key)["id"])
    assert len(set(ids)) == 1
    oid = ids[0]
    assert create(key, amount=250.00)["id"] == oid
    assert create(key, other)["id"] != oid
    create(key, restaurant=alternate, code=409)
    create(key, amount=251, code=409)
    for invalid in (None, "", "x" * 129):
        create(invalid, code=400)
    print("PASS: concurrent creates, customer key scope, amount/shop conflicts and validation")

    call("/api/orders/" + oid + "/status", shop, dict(status="ACCEPTED"), codes=(409,))
    cases = [({"tamper": True}, 401), ({"offset": -600}, 401), ({"offset": 600}, 401),
             ({"raw": b"{"}, 400), ({"amount": 251}, 409),
             ({"suffix": b" {}"}, 400), ({"suffix": b" invalid"}, 400)]
    for arguments, expected in cases:
        assert send(oid, run_id + "-payment", **arguments) == expected
        assert not paid(oid)
    print("PASS: payment gate, tampering, timestamps, amount and trailing JSON rejection")

    results = race(12, lambda _: send(oid, run_id + "-payment", suffix=b" \n"))
    assert sorted(results) == [200] + [409] * 11
    assert send(oid, run_id + "-another") == 409 and paid(oid)
    assert create(key)["paid"]
    call("/api/orders/" + oid + "/status", shop, dict(status="ACCEPTED"))
    print("PASS: simultaneous signed retries, valid whitespace and current paid response")

    for i in range(5):
        pair = [create(f"{run_id}-pair-{i}-{j}")["id"] for j in range(2)]
        results = race(2, lambda j: send(pair[j], f"{run_id}-shared-{i}"))
        assert sorted(results) == [200, 409]
        assert [paid(order) for order in pair] == [result == 200 for result in results]
    print("PASS: same signed event across different unpaid orders (five rounds)")

    cancelled = create(run_id + "-cancel")["id"]
    call("/api/orders/" + cancelled + "/status", customer, dict(status="CANCELLED"))
    assert send(cancelled, run_id + "-late") == 409 and not paid(cancelled)
    print("PASS: late payment after cancellation")


if __name__ == "__main__":
    main()
