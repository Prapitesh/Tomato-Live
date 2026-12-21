package live.tomato.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "rider_locations")
public class RiderLocation {
  @Id
  @Column(name = "rider_id")
  private UUID riderId;

  @Column(name = "lat")
  private double lat;

  @Column(name = "lng")
  private double lng;

  @Column(name = "seen_at")
  private Instant seenAt;

  protected RiderLocation() {}

  public UUID getRiderId() {
    return riderId;
  }

  public double getLat() {
    return lat;
  }

  public double getLng() {
    return lng;
  }

  public Instant getSeenAt() {
    return seenAt;
  }
}
