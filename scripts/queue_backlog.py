"""Regression for parked dispatch jobs. Run only on a fresh loopback disposable DB."""
import os
import subprocess
import sys
import time

from test import base, call


def sql(statement):
    return subprocess.check_output(
        ["psql", "-XAt", "-v", "ON_ERROR_STOP=1", "-c", statement],
        text=True,
    ).strip()


def main():
    if (os.getenv("PGDATABASE") != "tomato_queue_backlog_test"
            or os.getenv("PGHOST") not in ("localhost", "127.0.0.1")
            or not base.startswith(("http://127.0.0.1:", "http://localhost:"))
            or sql("select current_database()") != "tomato_queue_backlog_test"):
        raise SystemExit("Use a fresh local tomato_queue_backlog_test database only.")

    command = sys.argv[1] if len(sys.argv) > 1 else ""
    if command == "seed":
        assert sql("select count(*) from orders") == "0"
        actors = call("/api/eval/actors", data=dict(
            riders=0, customers=1, restaurants=1,
            near={"lat": -25, "lng": -100}, rider_capacity=1))
        customer = actors["customers"][0]["id"]
        shop = actors["restaurants"][0]["id"]
        count = sql(f"""
            with old as (
              insert into orders(customer_id,restaurant_id,idem_key,total,paid,status)
              select '{customer}','{shop}','backlog-'||i,250,true,'READY'
              from generate_series(1,300) i returning id
            ), paid as (
              insert into payments(event_id,order_id,amount)
              select 'backlog-'||id,id,250 from old
            ), queued as (
              insert into dispatch_jobs(order_id,run_at)
              select id,now()-interval '1 hour' from old returning order_id
            )
            select count(*) from queued
        """)
        assert count == "300", count
        print("PASS: 300 old READY jobs seeded in a separate synthetic zone")
    elif command == "check":
        assert sql("""select count(*) from dispatch_jobs j join orders o on o.id=j.order_id
                      where o.idem_key like 'backlog-%' and j.run_at<now()-interval '50 minutes'""") == "300"
        assert sql("select count(*) from orders where status='DELIVERED'") == "300"
        assert sql("""select count(*) from (select order_id from offers
                      where state='ACCEPTED' group by order_id having count(*)>1) d""") == "0"
        print("PASS: 300 old jobs stayed parked; 300 new unique deliveries completed")
        actors = call("/api/eval/actors", data=dict(
            riders=1, customers=0, restaurants=0,
            near={"lat": -25, "lng": -100}, rider_capacity=1))
        rider = actors["riders"][0]
        rp = "/api/riders/" + rider["id"]
        call(rp + "/location", rider, {"lat": -25, "lng": -100})
        for _ in range(40):
            offers = call(rp + "/offers", rider)["offers"]
            if offers:
                break
            time.sleep(.25)
        assert len(offers) == 1
        oid = offers[0]["order_id"]
        assert sql(f"select idem_key from orders where id='{oid}'").startswith("backlog-")
        call(rp + "/offers/" + offers[0]["offer_id"] + "/accept", rider, {})
        for status in ("PICKED_UP", "DELIVERED"):
            call("/api/orders/" + oid + "/status", rider, dict(status=status))
        print("PASS: parked order resumed and delivered when a fresh nearby rider appeared")
    else:
        raise SystemExit("Usage: queue_backlog.py seed|check")


if __name__ == "__main__":
    main()
