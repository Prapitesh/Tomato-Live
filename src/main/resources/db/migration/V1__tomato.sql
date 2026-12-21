create table actors (
 id uuid primary key default gen_random_uuid(),
 role text not null check(role in ('customer','restaurant','rider','admin')),
 lat double precision not null check(lat between -90 and 90),
 lng double precision not null check(lng between -180 and 180),
 capacity integer not null default 0,
 check((role='rider' and capacity between 1 and 10) or (role<>'rider' and capacity=0))
);

-- One current position per rider. No append-only ping log.
create table rider_locations (
 rider_id uuid primary key references actors,
 lat double precision not null check(lat between -90 and 90),
 lng double precision not null check(lng between -180 and 180),
 seen_at timestamptz not null default clock_timestamp()
);
create index location_box on rider_locations using gist (point(lng,lat));
create function km(a float8,b float8,c float8,d float8) returns float8
language sql immutable strict parallel safe as $$
 select 12742 * asin(sqrt(least(1.0,
   sin(radians(c-a)/2)^2 + cos(radians(a))*cos(radians(c))*sin(radians(d-b)/2)^2)))
$$;

create table orders (
 id uuid primary key default gen_random_uuid(),
 customer_id uuid not null references actors,
 restaurant_id uuid not null references actors,
 idem_key varchar(128) not null,
 total numeric(12,2) not null check(total>0),
 paid boolean not null default false,
 status text not null default 'PLACED' check(status in
 ('PLACED','ACCEPTED','READY','PICKED_UP','DELIVERED','CANCELLED')),
 rider_id uuid references actors,
 created_at timestamptz not null default now(),
 updated_at timestamptz not null default now(),
 unique(customer_id, idem_key),
 check(paid or status in ('PLACED','CANCELLED')),
 check(status not in ('PICKED_UP','DELIVERED') or rider_id is not null)
);
create index active_load on orders(rider_id) where status in ('READY','PICKED_UP');
create table payments (
 event_id varchar(128) primary key,
 order_id uuid unique not null references orders,
 amount numeric(12,2) not null check(amount>0),
 received_at timestamptz not null default now()
);
create table dispatch_jobs (
 order_id uuid primary key references orders,
 run_at timestamptz not null default now()
);
create index jobs_due on dispatch_jobs(run_at);
create table offers (
 id uuid primary key default gen_random_uuid(),
 order_id uuid not null references orders,
 rider_id uuid not null references actors,
 state text not null default 'OPEN' check(state in ('OPEN','EXPIRED','ACCEPTED','CLOSED')),
 expires_at timestamptz not null default clock_timestamp()+interval '30 seconds'
);
create unique index one_live_offer on offers(order_id) where state in ('OPEN','ACCEPTED');
create index inbox on offers(rider_id,expires_at) where state='OPEN';
create index offer_history on offers(order_id,rider_id,expires_at);
