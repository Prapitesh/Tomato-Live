package live.tomato.mapper;

import live.tomato.dto.OrderResponse;
import live.tomato.entity.Order;
import org.springframework.stereotype.Component;

@Component
public class OrderMapper {
  public OrderResponse toResponse(Order order) {
    return new OrderResponse(
        order.getId(),
        order.getCustomerId(),
        order.getRestaurantId(),
        order.getTotal(),
        order.isPaid(),
        order.getStatus(),
        order.getRiderId(),
        order.getCreatedAt(),
        order.getUpdatedAt());
  }
}
