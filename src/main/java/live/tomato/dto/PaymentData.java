package live.tomato.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.util.UUID;

public record PaymentData(@JsonProperty("order_id") UUID orderId, BigDecimal amount) {}
