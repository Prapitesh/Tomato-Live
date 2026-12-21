package live.tomato.repository.projection;

import java.time.Instant;
import java.util.UUID;

public interface TrackingSnapshot {
  UUID getId();

  String getStatus();

  boolean getPaid();

  UUID getRiderId();

  Double getLat();

  Double getLng();

  Instant getSeenAt();

  Boolean getOnline();

  int getStageSeconds();

  Integer getEtaMinutes();
}
