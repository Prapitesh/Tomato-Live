"""Small HTTP acceptance test. Creates synthetic actors and cancels an unpaid order."""
import concurrent.futures
import json
import os
import urllib.error
import urllib.request
import uuid

BASE = os.getenv("BASE_URL", "http://127.0.0.1:8080").rstrip("/")
opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def call(path, code=200, actor=None, payload=None, headers=None):
    h = {"Content-Type": "application/json", **(headers or {})}
    if actor:
        h["Authorization"] = "Bearer " + actor["token"]
    raw = None if payload is None else json.dumps(payload).encode()
    req = urllib.request.Request(BASE + path, raw, h)
    try:
        with opener.open(req, timeout=45) as response:
            status, body, response_headers = response.status, response.read(), response.headers
    except urllib.error.HTTPError as error:
        status, body, response_headers = error.code, error.read(), error.headers
    assert status in ((code,) if isinstance(code, int) else code), (path, status, body[:200])
    result = json.loads(body)
    if status >= 400:
        assert isinstance(result.get("error"), str), path
    return status, result, response_headers


def main():
    _, spec, _ = call("/v3/api-docs")
    required = {
        ("/api/eval/actors", "post"), ("/api/orders", "post"),
        ("/api/orders/{id}", "get"), ("/api/orders/{id}/status", "post"),
        ("/api/orders/{id}/track", "get"), ("/api/riders/{id}/location", "post"),
        ("/api/riders/{id}/offers", "get"),
        ("/api/riders/{id}/offers/{offerId}/accept", "post"),
        ("/api/payments/webhook", "post"), ("/api/support/ask", "post"),
    }
    assert all(verb in spec["paths"].get(path, {}) for path, verb in required)
    with opener.open(BASE + "/docs", timeout=45) as response:
        assert response.status == 200
    print("PASS: required OpenAPI contract and /docs", flush=True)
    near = {"lat": 18.79, "lng": 79.86}
    payload = dict(riders=2, restaurants=1, customers=2, near=near, rider_capacity=2)
    call("/api/eval/actors", 400, payload={**payload, "riders": -1})
    _, actors, _ = call("/api/eval/actors", payload=payload)
    r, r2 = actors["riders"]
    c, other = actors["customers"]
    s = actors["restaurants"][0]
    assert r["capacity"] == 2
    body = dict(restaurant_id=s["id"], total=250)
    h = {"Idempotency-Key": str(uuid.uuid4())}
    call("/api/orders", 401, payload=body, headers=h)
    call("/api/orders", 403, actor=r, payload=body, headers=h)
    _, order, headers = call("/api/orders", actor=c, payload=body, headers=h)
    assert headers.get("X-Request-Id") and order["status"] == "PLACED" and order["total"] == 250
    oid = order["id"]
    path = "/api/orders/" + oid
    try:
        assert call("/api/orders", actor=c, payload=body, headers=h)[1]["id"] == oid
        call("/api/orders", 409, actor=c, payload={**body, "total": 251}, headers=h)
        call(path, 403, actor=other)
        call(path + "/track", 403, actor=other)
        stream_request = urllib.request.Request(
            BASE + path + "/track",
            headers={"Authorization": "Bearer " + c["token"], "Accept": "text/event-stream"},
        )
        with opener.open(stream_request, timeout=15) as stream:
            assert "text/event-stream" in stream.headers["Content-Type"]
            snapshot = json.loads(next(line[5:] for line in stream if line.startswith(b"data:")))
            assert snapshot["id"] == oid and snapshot["status"] == "PLACED"
            assert snapshot["eta_minutes"] is None
        print("PASS: M5 authenticated SSE tracking and unavailable ETA before assignment", flush=True)
        assert call(path, actor=s)[1]["id"] == oid
        call(path + "/status", 409, actor=s, payload={"status": "ACCEPTED"})
        call(path + "/status", 409, actor=s, payload={"status": "READY"})
        print("PASS: M1 roles/validation/errors and M2 idempotency/payment gate", flush=True)
        rp = "/api/riders/" + r["id"]
        call(rp + "/location", 403, actor=r2, payload=near)
        call(rp + "/location", 400, actor=r, payload={"lat": 100, "lng": 50})
        with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
            results = list(pool.map(lambda _: call(rp + "/location", (200, 429), actor=r, payload=near), range(8)))
        assert sum(row[0] == 200 for row in results) == 6
        assert all(0 < int(row[2]["Retry-After"]) <= 20 for row in results if row[0] == 429)
        assert call("/api/riders/" + r2["id"] + "/location", actor=r2, payload=near)[1]["online"]
        print("PASS: M3 location ownership and input validation; B3 independent rider rate limit", flush=True)
        call("/api/payments/webhook", 400, payload={})
        print("PASS: M6 missing signature validation", flush=True)
    finally:
        assert call(path + "/status", actor=c, payload={"status": "CANCELLED"})[1]["status"] == "CANCELLED"
        print("PASS: M2 cancellation of unpaid order", flush=True)


if __name__ == "__main__":
    main()
