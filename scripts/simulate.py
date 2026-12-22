"""Synthetic 100-rider simulator. Use an idle evaluation DB; deadline is 120 seconds."""
import argparse
import math
import random
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from test import call, pay, require_webhook_secret


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("orders", nargs="?", type=int, default=200)
    parser.add_argument("--placement-workers", type=int, default=16,
                        help="Concurrent placement clients; use 8 on constrained hosting")
    args = parser.parse_args()
    n = args.orders
    if not 1 <= args.placement_workers <= 32:
        parser.error("--placement-workers must be between 1 and 32")
    if n <= 0:
        raise SystemExit("Order count must be positive.")

    require_webhook_secret()

    # Isolate repeat runs spatially, including unfinished fixtures from older runs.
    # These are arbitrary synthetic coordinates, not a real user's location.
    rng = random.SystemRandom()
    near = dict(lat=round(rng.uniform(10, 30), 5), lng=round(rng.uniform(73, 87), 5))
    print("Synthetic test zone:", near, flush=True)
    print("Placement workers:", args.placement_workers, flush=True)
    actors = call("/api/eval/actors", data=dict(riders=100, customers=10,
                  restaurants=1, near=near, rider_capacity=2))
    riders = actors["riders"]
    restaurant = actors["restaurants"][0]
    stop = threading.Event()
    lock = threading.Lock()
    created = set()
    ready = set()
    assigned = set()
    delivered = {}
    rejected = 0

    def ping(i):
        rider = riders[i]
        angle = i + time.monotonic() / 10
        call("/api/riders/" + rider["id"] + "/location", rider,
             dict(lat=near["lat"] + .002 * math.sin(angle),
                  lng=near["lng"] + .002 * math.cos(angle)))

    # Provision and seed rider positions before starting the order arrival clock.
    setup = time.monotonic()
    with ThreadPoolExecutor(max_workers=12) as pool:
        list(pool.map(ping, range(100)))
    print("100 riders online; initial pings in", round(time.monotonic() - setup, 1), "s", flush=True)
    start = time.monotonic()
    deadline = start + 120

    def move():
        # Stagger 20 riders per second instead of bursting 100 updates at once.
        # Each group is scheduled once per five-second cycle.
        with ThreadPoolExecutor(max_workers=8) as pool:
            stop.wait(1)
            group = 0
            while not stop.is_set():
                tick = time.monotonic()
                list(pool.map(ping, range(group * 20, (group + 1) * 20)))
                group = (group + 1) % 5
                stop.wait(max(0.05, 1 + tick - time.monotonic()))

    def place(i):
        if stop.wait(max(0, start+i*.04-time.monotonic())) or time.monotonic() >= deadline:
            return
        customer = actors["customers"][i % 10]
        oid = call("/api/orders", customer,
                   dict(restaurant_id=restaurant["id"], total=250),
                   {"Idempotency-Key": str(i)})["id"]
        with lock:
            assert oid not in created, "Duplicate order ID"
            created.add(oid)
        pay(oid)
        for status in ("ACCEPTED", "READY"):
            call("/api/orders/" + oid + "/status", restaurant, dict(status=status))
        with lock:
            ready.add(oid)

    def deliver(rider):
        nonlocal rejected
        if stop.is_set():
            return
        rp = "/api/riders/" + rider["id"] + "/offers"
        batch = call(rp, rider)["offers"]
        assert len(batch) <= 2, "Rider received over-capacity offers"
        for offer in batch:
            oid = offer["order_id"]
            with lock:
                assert oid in created, "Another test's order appeared; use an idle evaluation zone"
                assert oid not in delivered, "Delivered order was offered again"
            # An offer can expire between GET and POST. Rejection is legal; never
            # count it as an accepted assignment or completed delivery.
            assignment = call(rp + "/" + offer["offer_id"] + "/accept", rider, {}, codes=(200, 409))
            if isinstance(assignment, str):
                with lock:
                    rejected += 1
                continue
            assert assignment["order_id"] == oid and assignment["rider_id"] == rider["id"]
            with lock:
                assert oid not in assigned, "Duplicate successful assignment"
                assigned.add(oid)
            for status in ("PICKED_UP", "DELIVERED"):
                response = call("/api/orders/" + oid + "/status", rider, dict(status=status))
                assert response["status"] == status
            with lock:
                assert oid not in delivered, "Duplicate successful delivery"
                delivered[oid] = time.monotonic()

    def dispatch():
        with ThreadPoolExecutor(max_workers=16) as pool:
            # Poll in staggered groups so empty inboxes do not overwhelm writes.
            group = 0
            while not stop.is_set():
                with lock:
                    outstanding = len(created) - len(delivered)
                if outstanding == 0:
                    stop.wait(.25)
                    continue
                tick = time.monotonic()
                list(pool.map(deliver, riders[group * 20:(group + 1) * 20]))
                group = (group + 1) % 5
                stop.wait(max(.1, .6 + tick - time.monotonic()))

    with ThreadPoolExecutor(max_workers=2) as workers, ThreadPoolExecutor(max_workers=args.placement_workers) as placement:
        moving = workers.submit(move)
        dispatching = workers.submit(dispatch)
        placements = [placement.submit(place, i) for i in range(n)]
        try:
            while True:
                for task in [moving, dispatching, *placements]:
                    if task.done():
                        task.result()
                with lock:
                    counts = (len(created), len(ready), len(delivered), rejected, len(assigned))
                    complete = len(delivered) == n and len(ready) == n
                    last_delivery = max(delivered.values(), default=start)
                elapsed = time.monotonic() - start
                print(f"{counts[0]} created, {counts[1]} ready, {counts[2]} delivered; "
                      f"{counts[4]} assigned; {counts[3]} rejected accepts; {elapsed:.1f} s", flush=True)
                if complete:
                    assert last_delivery <= deadline, "Delivery deadline exceeded"
                    print(f"PASS: {n} unique deliveries in {last_delivery-start:.1f} s", flush=True)
                    break
                if elapsed >= 120:
                    raise AssertionError(f"120-second deadline exceeded: {counts[4]}/{n} assigned, {counts[2]}/{n} delivered")
                stop.wait(1)
        finally:
            stop.set()
            for task in placements:
                task.cancel()
            moving.result()
            dispatching.result()


if __name__ == "__main__":
    main()
