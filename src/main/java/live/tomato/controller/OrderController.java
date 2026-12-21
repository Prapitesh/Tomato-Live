package live.tomato.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import live.tomato.dto.CreateOrderRequest;
import live.tomato.dto.OrderResponse;
import live.tomato.dto.UpdateOrderStatusRequest;
import live.tomato.security.AuthenticatedActor;
import live.tomato.service.OrderService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
  private final OrderService orderService;

  public OrderController(OrderService orderService) {
    this.orderService = orderService;
  }

  @PostMapping
  public OrderResponse createOrder(
      @AuthenticationPrincipal Jwt jwt,
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody CreateOrderRequest request) {
    return orderService.createOrder(AuthenticatedActor.from(jwt), key, request);
  }

  @GetMapping("/{id}")
  public OrderResponse getOrder(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    return orderService.getOrder(AuthenticatedActor.from(jwt), id);
  }

  @PostMapping("/{id}/status")
  public OrderResponse updateStatus(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody UpdateOrderStatusRequest request) {
    return orderService.updateStatus(AuthenticatedActor.from(jwt), id, request.status());
  }
}
