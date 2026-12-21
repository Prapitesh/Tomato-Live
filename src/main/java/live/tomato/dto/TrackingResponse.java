package live.tomato.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.UUID;
import live.tomato.enums.OrderStatus;

public record TrackingResponse(
    UUID id,
    OrderStatus status,
    boolean paid,
    @JsonProperty("rider_id") UUID riderId,
    Double lat,
    Double lng,
    @JsonProperty("seen_at") Instant seenAt,
    Boolean online,
    @JsonProperty("stage_seconds") int stageSeconds,
    @JsonProperty("eta_minutes") Integer etaMinutes) {}
