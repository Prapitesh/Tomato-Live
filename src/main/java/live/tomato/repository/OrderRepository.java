package live.tomato.repository;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import live.tomato.entity.Order;
import live.tomato.enums.OrderStatus;
import live.tomato.repository.projection.RouteOrder;
import live.tomato.repository.projection.TrackingSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface OrderRepository extends JpaRepository<Order, UUID> {

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select o from DeliveryOrder o where o.id=:id")
  Optional<Order> lockById(UUID id);

  Optional<Order> findByCustomerIdAndIdemKey(UUID customerId, String idemKey);

  long countByRiderIdAndStatusIn(UUID riderId, Collection<OrderStatus> statuses);

  @Query(
      value =
          """
          select o.id as "orderId",o.restaurant_id as "shopId",o.status,
            s.lat as "pickupLat",s.lng as "pickupLng",c.lat as "dropLat",c.lng as "dropLng"
          from orders o join actors s on s.id=o.restaurant_id join actors c on c.id=o.customer_id
          where o.rider_id=:riderId and o.status in ('READY','PICKED_UP')
          order by o.created_at,o.id
          """,
      nativeQuery = true)
  List<RouteOrder> findRouteOrders(UUID riderId);

  // The database decides the winner when identical keys arrive together.
  @Query(
      value =
          """
          with inserted as (
            insert into orders(customer_id,restaurant_id,idem_key,total)
            select :customerId,id,:key,:total from actors where id=:restaurantId and role='restaurant'
            on conflict(customer_id,idem_key) do nothing returning *
          )
          select * from inserted
          """,
      nativeQuery = true)
  Optional<Order> insertIfAbsent(UUID customerId, UUID restaurantId, String key, BigDecimal total);

  // One snapshot per watched order. Estimate travel at 20 km/h plus two minutes for pickup.
  @Query(
      value =
          """
          select o.id,o.status,o.paid,o.rider_id as "riderId",l.lat,l.lng,l.seen_at as "seenAt",
              l.seen_at>now()-interval '60 seconds' as online,
              cast(extract(epoch from now()-o.updated_at) as integer) as "stageSeconds",
              cast(case when o.status='DELIVERED' then 0
                   when l.seen_at is null or l.seen_at<=now()-interval '60 seconds' then null
                   when o.status='PICKED_UP' then ceil(3*km(l.lat,l.lng,c.lat,c.lng))
                   else 2+ceil(3*(km(l.lat,l.lng,s.lat,s.lng)+km(s.lat,s.lng,c.lat,c.lng)))
              end as integer) as "etaMinutes"
          from orders o join actors s on s.id=o.restaurant_id join actors c on c.id=o.customer_id
          left join rider_locations l on l.rider_id=o.rider_id and o.status in ('READY','PICKED_UP')
          where o.id=:id
          """,
      nativeQuery = true)
  TrackingSnapshot getSnapshot(UUID id);
}
