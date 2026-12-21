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
          "insert into payments(event_id,order_id,amount) values(:eventId,:orderId,:amount) on"
              + " conflict do nothing",
      nativeQuery = true)
  int insertIfNew(String eventId, UUID orderId, BigDecimal amount);
}
