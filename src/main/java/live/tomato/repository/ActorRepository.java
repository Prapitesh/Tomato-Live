package live.tomato.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import live.tomato.entity.Actor;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ActorRepository extends JpaRepository<Actor, UUID> {

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select a from Actor a where a.id=:id")
  Optional<Actor> lockById(UUID id);

  @Query(value = "select exists(select 1 from actors where role='admin')", nativeQuery = true)
  boolean adminExists();

  @Query(value = "select pg_advisory_xact_lock(741920261221::bigint)::text", nativeQuery = true)
  String lockAdminBootstrap();

  // PostgreSQL spatial index shortlist and SKIP LOCKED keep independent workers moving.
  @Query(
      value =
          """
          select a.id from orders o join actors shop on shop.id=o.restaurant_id
          join rider_locations loc on point(loc.lng,loc.lat) <@ box(
              point(shop.lng-(:radiusKm / 100.0)/greatest(0.00001,cos(radians(shop.lat))),shop.lat-(:radiusKm / 100.0)),
              point(shop.lng+(:radiusKm / 100.0)/greatest(0.00001,cos(radians(shop.lat))),shop.lat+(:radiusKm / 100.0)))
          join actors a on a.id=loc.rider_id
          where o.id=:orderId and o.status='READY' and o.rider_id is null
            and loc.seen_at>clock_timestamp()-interval '60 seconds'
            and km(shop.lat,shop.lng,loc.lat,loc.lng)<=:radiusKm
            and (select count(*) from orders x where x.rider_id=a.id and x.status in ('READY','PICKED_UP'))
               + (select count(*) from offers f where f.rider_id=a.id and state='OPEN' and expires_at>now()) < a.capacity
            and not exists(select 1 from offers f where f.order_id=o.id and f.rider_id=a.id
               and f.expires_at>now()-interval '60 seconds')
          order by km(shop.lat,shop.lng,loc.lat,loc.lng),
            exists(select 1 from orders active
              join actors prior on prior.id=active.customer_id
              join actors dest on dest.id=o.customer_id
              where active.rider_id=a.id and active.restaurant_id=shop.id and active.status='READY'
              and km(prior.lat,prior.lng,dest.lat,dest.lng)<=1) desc, a.id
          limit 1 for update of a skip locked
          """,
      nativeQuery = true)
  Optional<UUID> findNearestAvailableRider(UUID orderId, double radiusKm);

  // Called after findNearestAvailableRider has acquired the rider row lock.
  // A new READ COMMITTED statement sees reservations committed since the ranking snapshot.
  @Query(
      value =
          """
          select exists(select 1 from actors a join rider_locations loc on loc.rider_id=a.id
            where a.id=:riderId and loc.seen_at>clock_timestamp()-interval '60 seconds'
              and (select count(*) from orders o where o.rider_id=a.id
                   and o.status in ('READY','PICKED_UP'))
                + (select count(*) from offers f where f.rider_id=a.id
                   and f.state='OPEN' and f.expires_at>clock_timestamp()) < a.capacity)
          """,
      nativeQuery = true)
  boolean hasDispatchSlot(UUID riderId);
}
