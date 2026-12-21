package live.tomato.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import live.tomato.enums.OrderStatus;

@Entity(name = "DeliveryOrder")
@Table(name = "orders")
public class Order {
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  @Column(name = "id")
  private UUID id;

  @Column(name = "customer_id")
  private UUID customerId;

  @Column(name = "restaurant_id")
  private UUID restaurantId;

  @Column(name = "idem_key", length = 128)
  private String idemKey;

  @Column(name = "total", precision = 12, scale = 2)
  private BigDecimal total;

  @Column(name = "paid")
  private boolean paid;

  @Enumerated(EnumType.STRING)
  @Column(name = "status")
  private OrderStatus status;

  @Column(name = "rider_id")
  private UUID riderId;

  @Column(name = "created_at")
  private Instant createdAt;

  @Column(name = "updated_at")
  private Instant updatedAt;

  protected Order() {}

  public void changeStatus(OrderStatus next) {
    status = next;
    updatedAt = Instant.now();
  }

  public void markPaid() {
    paid = true;
    updatedAt = Instant.now();
  }

  public void assignRider(UUID id) {
    riderId = id;
    updatedAt = Instant.now();
  }

  public UUID getId() {
    return id;
  }

  public UUID getCustomerId() {
    return customerId;
  }

  public UUID getRestaurantId() {
    return restaurantId;
  }

  public String getIdemKey() {
    return idemKey;
  }

  public BigDecimal getTotal() {
    return total;
  }

  public boolean isPaid() {
    return paid;
  }

  public OrderStatus getStatus() {
    return status;
  }

  public UUID getRiderId() {
    return riderId;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }
}
