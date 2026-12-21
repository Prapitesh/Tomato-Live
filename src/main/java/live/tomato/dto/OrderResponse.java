package live.tomato.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import live.tomato.enums.OrderStatus;

public record OrderResponse(
    UUID id,
    @JsonProperty("customer_id") UUID customerId,
    @JsonProperty("restaurant_id") UUID restaurantId,
    BigDecimal total,
    boolean paid,
    OrderStatus status,
    @JsonProperty("rider_id") UUID riderId,
    @JsonProperty("created_at") Instant createdAt,
    @JsonProperty("updated_at") Instant updatedAt) {}
