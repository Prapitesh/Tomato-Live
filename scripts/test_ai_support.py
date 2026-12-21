import json
import os
import urllib.request
import uuid

BASE_URL = os.environ.get("BASE_URL", "http://127.0.0.1:8080").rstrip("/")


def request(path, method="GET", body=None, headers=None):
    data = None if body is None else json.dumps(body).encode("utf-8")
    request_headers = {"Content-Type": "application/json"}
    if headers:
        request_headers.update(headers)
    req = urllib.request.Request(
        BASE_URL + path, data=data, headers=request_headers, method=method
    )
    with urllib.request.urlopen(req, timeout=120) as response:
        return json.loads(response.read().decode("utf-8"))


def main():
    actors = request(
        "/api/eval/actors",
        "POST",
        {
            "riders": 0,
            "restaurants": 1,
            "customers": 1,
            "near": {"lat": 17.42, "lng": 78.47},
            "rider_capacity": 2,
        },
    )
    customer = actors["customers"][0]
    restaurant = actors["restaurants"][0]
    auth = {"Authorization": "Bearer " + customer["token"]}

    order = request(
        "/api/orders",
        "POST",
        {"restaurant_id": restaurant["id"], "total": 250},
        {**auth, "Idempotency-Key": "ai-support-" + str(uuid.uuid4())},
    )
    assert order["status"] == "PLACED" and order["paid"] is False

    try:
        where = request(
            "/api/support/ask",
            "POST",
            {"order_id": order["id"], "question": "Where is my order?"},
            auth,
        )
        assert where["facts"]["id"] == order["id"]
        assert where["facts"]["status"] == "PLACED"
        assert where["facts"]["lat"] is None
        assert where["facts"]["eta_minutes"] is None

        why = request(
            "/api/support/ask",
            "POST",
            {"order_id": order["id"], "question": "Why is my order late?"},
            auth,
        )
        assert why["facts"]["id"] == order["id"]
        assert why["delay_reason"] == "AWAITING_PAYMENT"
        print("AI support tool-call checks passed.")
        print("Order:", order["id"])
        print("Where:", where["answer"])
        print("Why:", why["answer"])
        print("Delay classification:", why["delay_reason"])
    finally:
        cancelled = request(
            "/api/orders/" + order["id"] + "/status",
            "POST",
            {"status": "CANCELLED"},
            auth,
        )
        assert cancelled["status"] == "CANCELLED"


if __name__ == "__main__":
    main()
