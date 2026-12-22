package live.tomato.repository;

import java.math.BigDecimal;
import java.util.UUID;
import live.tomato.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface PaymentRepository extends JpaRepository<Payment, String> {

  // An event ID can be replayed concurrently against another order.
  @Modifying
  @Query(
      value =
          """
          with eligible as materialized (
            select id from orders where id=:orderId and not paid
              and status='PLACED' and total=:amount for update
          ), recorded as (
            insert into payments(event_id,order_id,amount)
            select :eventId,id,:amount from eligible on conflict do nothing returning order_id
          )
          update orders o set paid=true,updated_at=clock_timestamp()
          from recorded where o.id=recorded.order_id
          """,
      nativeQuery = true)
  int recordAndMarkPaid(String eventId, UUID orderId, BigDecimal amount);
}
