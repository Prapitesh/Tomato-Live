package live.tomato.dto;

import jakarta.validation.constraints.NotNull;
import live.tomato.enums.OrderStatus;

public record UpdateOrderStatusRequest(@NotNull OrderStatus status) {}
