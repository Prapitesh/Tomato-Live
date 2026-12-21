package live.tomato.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payments")
public class Payment {
  @Id
  @Column(name = "event_id", length = 128)
  private String eventId;

  @Column(name = "order_id")
  private UUID orderId;

  @Column(name = "amount", precision = 12, scale = 2)
  private BigDecimal amount;

  @Column(name = "received_at")
  private Instant receivedAt;

  protected Payment() {}

  public String getEventId() {
    return eventId;
  }

  public UUID getOrderId() {
    return orderId;
  }

  public BigDecimal getAmount() {
    return amount;
  }

  public Instant getReceivedAt() {
    return receivedAt;
  }
}
