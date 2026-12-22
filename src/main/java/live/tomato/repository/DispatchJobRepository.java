package live.tomato.repository;

import java.util.Optional;
import java.util.UUID;
import live.tomato.entity.DispatchJob;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface DispatchJobRepository extends JpaRepository<DispatchJob, UUID> {

  // Park jobs with no fresh, available rider within the maximum search radius. Expired open
  // offers still get a cleanup turn even when all nearby riders have gone offline.
  @Query(
      value =
          """
select j.order_id from dispatch_jobs j
join orders o on o.id=j.order_id
join actors shop on shop.id=o.restaurant_id
where j.run_at<=now() and (
  exists(select 1 from offers f where f.order_id=j.order_id
         and f.state='OPEN' and f.expires_at<=clock_timestamp())
  or exists(select 1 from rider_locations loc join actors r on r.id=loc.rider_id
            where loc.seen_at>clock_timestamp()-interval '60 seconds'
              and (select count(*) from orders assigned where assigned.rider_id=r.id
                   and assigned.status in ('READY','PICKED_UP'))
                + (select count(*) from offers reserved where reserved.rider_id=r.id
                   and reserved.state='OPEN' and reserved.expires_at>clock_timestamp()) < r.capacity
              and not exists(select 1 from offers recent where recent.order_id=j.order_id
                   and recent.rider_id=r.id and recent.expires_at>now()-interval '60 seconds')
              and point(loc.lng,loc.lat) <@ box(
                point(shop.lng-(8.0/100.0)/greatest(0.00001,cos(radians(shop.lat))),shop.lat-8.0/100.0),
                point(shop.lng+(8.0/100.0)/greatest(0.00001,cos(radians(shop.lat))),shop.lat+8.0/100.0))
              and km(shop.lat,shop.lng,loc.lat,loc.lng)<=8.0)
)
order by j.run_at,j.order_id limit 1 for update of j skip locked
""",
      nativeQuery = true)
  Optional<UUID> lockNextDueOrder();

  @Query(
      value =
          """
          select j.order_id from dispatch_jobs j join offers f on f.order_id=j.order_id
          where f.id=:offerId and f.rider_id=:riderId and f.state='OPEN' for update of j
          """,
      nativeQuery = true)
  Optional<UUID> lockJobForOffer(UUID offerId, UUID riderId);

  // Stop after the third waiting order. Outstanding offers still count until accepted.
  @Query(
      value =
          """
          select count(*)=3 from (
            select 1 from dispatch_jobs j join orders o on o.id=j.order_id
            where o.restaurant_id=(select restaurant_id from orders where id=:orderId)
            limit 3
          ) waiting
          """,
      nativeQuery = true)
  boolean isSurging(UUID orderId);

  @Modifying
  @Query(
      value =
          "update dispatch_jobs set run_at=clock_timestamp()+interval '2 seconds' where"
              + " order_id=:orderId",
      nativeQuery = true)
  int scheduleRetry(UUID orderId);

  @Modifying
  @Query(value = "insert into dispatch_jobs(order_id) values(:orderId)", nativeQuery = true)
  int enqueue(UUID orderId);

  // Reserve and schedule the 30-second expiry in one SQL statement, under the job and rider locks.
  @Modifying
  @Query(
      value =
          """
          with reserved as (
            insert into offers(order_id,rider_id)
            select :orderId,a.id from actors a join rider_locations loc on loc.rider_id=a.id
            where a.id=:riderId and loc.seen_at>clock_timestamp()-interval '60 seconds'
              and (select count(*) from orders o where o.rider_id=a.id
                   and o.status in ('READY','PICKED_UP'))
                + (select count(*) from offers f where f.rider_id=a.id
                   and f.state='OPEN' and f.expires_at>clock_timestamp()) < a.capacity
            returning expires_at
          )
          update dispatch_jobs j set run_at=reserved.expires_at from reserved
          where j.order_id=:orderId
          """,
      nativeQuery = true)
  int createOfferAndScheduleExpiry(UUID orderId, UUID riderId);

  // Job and rider are already locked; this fresh snapshot observes concurrent reservations.
  // Any failure returns zero and the service rolls back the entire statement.
  @Modifying
  @Query(
      value =
          """
          with accepted as (
            update offers f set state='ACCEPTED'
            where f.id=:offerId and f.rider_id=:riderId and f.order_id=:orderId
              and f.state='OPEN' and f.expires_at>clock_timestamp()
              and exists(select 1 from rider_locations loc where loc.rider_id=:riderId
                         and loc.seen_at>clock_timestamp()-interval '60 seconds')
              and (select count(*) from orders o where o.rider_id=:riderId
                   and o.status in ('READY','PICKED_UP')) < :capacity
            returning order_id
          ), assigned as (
            update orders o set rider_id=:riderId,updated_at=clock_timestamp()
            from accepted where o.id=accepted.order_id and o.rider_id is null and o.status='READY'
            returning o.id
          )
          delete from dispatch_jobs j using assigned where j.order_id=assigned.id
          """,
      nativeQuery = true)
  int acceptAssignAndRemoveJob(UUID orderId, UUID riderId, UUID offerId, int capacity);
}
