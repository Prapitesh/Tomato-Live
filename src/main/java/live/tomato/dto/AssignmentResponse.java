package live.tomato.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.UUID;

public record AssignmentResponse(
    @JsonProperty("order_id") UUID orderId, @JsonProperty("rider_id") UUID riderId) {}
