-- Read-only verification in pgAdmin Query Tool, connected to tomato_live.
select current_database(), current_schema();
select version, description, success from flyway_schema_history order by installed_rank;
select table_name from information_schema.tables where table_schema='public' order by table_name;
select order_id,count(*) from offers where state='ACCEPTED' group by order_id having count(*)>1;
select a.id,a.capacity,count(o.id) as active_orders
from actors a join orders o on o.rider_id=a.id and o.status in ('READY','PICKED_UP')
group by a.id having count(o.id)>a.capacity;
