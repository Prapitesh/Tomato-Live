-- Read-only verification in pgAdmin Query Tool, connected to tomato_live.
select current_database(), current_schema();
select version, description, success from flyway_schema_history order by installed_rank;
select table_name from information_schema.tables where table_schema='public' order by table_name;
select order_id,count(*) from offers where state='ACCEPTED' group by order_id having count(*)>1;
select a.id,a.capacity,count(o.id) as active_orders
from actors a join orders o on o.rider_id=a.id and o.status in ('READY','PICKED_UP')
group by a.id having count(o.id)>a.capacity;

-- Compare counts before and after a run in an isolated database.
select role, count(*) from actors group by role;
select status, paid, count(*) from orders group by status, paid;
select count(*) as delivered_with_matching_payment_and_assignment
from orders o
join payments p on p.order_id=o.id and p.amount=o.total
join offers f on f.order_id=o.id and f.rider_id=o.rider_id and f.state='ACCEPTED'
where o.paid and o.status='DELIVERED';
select count(*) as current_locations from rider_locations;
select count(*) as pending_jobs from dispatch_jobs;
