package live.tomato.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.UUID;

public record CreateOrderRequest(
    @JsonProperty("restaurant_id") @NotNull UUID restaurantId,
    @NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal total) {}
