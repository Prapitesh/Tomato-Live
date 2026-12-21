package live.tomato.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import live.tomato.enums.OfferState;

@Entity
@Table(name = "offers")
public class Offer {
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  @Column(name = "id")
  private UUID id;

  @Column(name = "order_id")
  private UUID orderId;

  @Column(name = "rider_id")
  private UUID riderId;

  @Enumerated(EnumType.STRING)
  @Column(name = "state")
  private OfferState state;

  @Column(name = "expires_at")
  private Instant expiresAt;

  protected Offer() {}

  public UUID getId() {
    return id;
  }

  public UUID getOrderId() {
    return orderId;
  }

  public UUID getRiderId() {
    return riderId;
  }

  public OfferState getState() {
    return state;
  }

  public Instant getExpiresAt() {
    return expiresAt;
  }
}
