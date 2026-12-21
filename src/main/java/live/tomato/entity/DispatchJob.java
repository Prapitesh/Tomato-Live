package live.tomato.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "dispatch_jobs")
public class DispatchJob {
  @Id
  @Column(name = "order_id")
  private UUID orderId;

  @Column(name = "run_at")
  private Instant runAt;

  protected DispatchJob() {}

  public DispatchJob(UUID orderId) {
    this.orderId = orderId;
    this.runAt = Instant.now();
  }

  public UUID getOrderId() {
    return orderId;
  }

  public Instant getRunAt() {
    return runAt;
  }
}
