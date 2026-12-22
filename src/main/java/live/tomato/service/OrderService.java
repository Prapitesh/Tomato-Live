package live.tomato.service;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

import java.util.UUID;
import live.tomato.dto.CreateOrderRequest;
import live.tomato.dto.OrderResponse;
import live.tomato.entity.Order;
import live.tomato.enums.OrderStatus;
import live.tomato.enums.Role;
import live.tomato.mapper.OrderMapper;
import live.tomato.repository.DispatchJobRepository;
import live.tomato.repository.OrderRepository;
import live.tomato.security.AuthenticatedActor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrderService {
  private final OrderRepository orderRepository;
  private final DispatchJobRepository dispatchJobRepository;
  private final OrderMapper orderMapper;

  public OrderService(
      OrderRepository orderRepository,
      DispatchJobRepository dispatchJobRepository,
      OrderMapper orderMapper) {
    this.orderRepository = orderRepository;
    this.dispatchJobRepository = dispatchJobRepository;
    this.orderMapper = orderMapper;
  }

  @Transactional
  public OrderResponse createOrder(
      AuthenticatedActor actor, String key, CreateOrderRequest request) {
    actor.requireRole(Role.CUSTOMER);
    if (key.isBlank() || key.length() > 128)
      throw new ResponseStatusException(BAD_REQUEST, "Invalid Idempotency-Key");
    Order order =
        orderRepository
            .insertIfAbsent(actor.id(), request.restaurantId(), key, request.total())
            // A conflicting insert may have committed after the INSERT snapshot.
            // Read it in a separate statement only when no new row was returned.
            .or(() -> orderRepository.findByCustomerIdAndIdemKey(actor.id(), key))
            .orElseThrow(() -> new ResponseStatusException(BAD_REQUEST, "Unknown restaurant"));
    if (!order.getRestaurantId().equals(request.restaurantId())
        || order.getTotal().compareTo(request.total()) != 0)
      throw new ResponseStatusException(CONFLICT, "Key already used with different order");
    return orderMapper.toResponse(order);
  }

  public OrderResponse getOrder(AuthenticatedActor actor, UUID id) {
    Order order = orderRepository.findById(id).orElseThrow(this::missingOrder);
    switch (actor.role()) {
      case CUSTOMER -> actor.requireOwner(Role.CUSTOMER, order.getCustomerId());
      case RESTAURANT -> actor.requireOwner(Role.RESTAURANT, order.getRestaurantId());
      case RIDER -> actor.requireOwner(Role.RIDER, order.getRiderId());
      case ADMIN -> {
        /* Admins may read any order. */
      }
    }
    return orderMapper.toResponse(order);
  }

  private ResponseStatusException missingOrder() {
    return new ResponseStatusException(NOT_FOUND, "Order missing");
  }

  @Transactional
  public OrderResponse updateStatus(AuthenticatedActor actor, UUID id, OrderStatus next) {
    if (next != OrderStatus.CANCELLED && next != OrderStatus.PLACED) {
      var changed =
          orderRepository.transitionAndEnqueue(id, actor.id(), actor.role().claim(), next.name());
      if (changed.isPresent()) return orderMapper.toResponse(changed.get());
    }
    // Preserve precise ownership/state/not-found errors and the cancellation rules.
    Order order = orderRepository.lockById(id).orElseThrow(this::missingOrder);
    if (!canTransition(actor, order, next))
      throw new ResponseStatusException(CONFLICT, "Illegal transition or payment pending");
    order.changeStatus(next);
    if (next == OrderStatus.READY) dispatchJobRepository.enqueue(id);
    return orderMapper.toResponse(order);
  }

  private boolean canTransition(AuthenticatedActor actor, Order order, OrderStatus next) {
    OrderStatus current = order.getStatus();
    return switch (next) {
      case ACCEPTED, READY -> {
        actor.requireOwner(Role.RESTAURANT, order.getRestaurantId());
        yield next == OrderStatus.ACCEPTED
            ? current == OrderStatus.PLACED && order.isPaid()
            : current == OrderStatus.ACCEPTED;
      }
      case PICKED_UP, DELIVERED -> {
        actor.requireRole(Role.RIDER);
        if (order.getRiderId() == null) yield false;
        actor.requireOwner(Role.RIDER, order.getRiderId());
        yield current
            == (next == OrderStatus.PICKED_UP ? OrderStatus.READY : OrderStatus.PICKED_UP);
      }
      case CANCELLED -> {
        switch (actor.role()) {
          case CUSTOMER -> actor.requireOwner(Role.CUSTOMER, order.getCustomerId());
          case RESTAURANT -> actor.requireOwner(Role.RESTAURANT, order.getRestaurantId());
          case RIDER -> throw new ResponseStatusException(FORBIDDEN, "Cannot cancel");
          case ADMIN -> {
            /* Cancellation still requires an eligible state. */
          }
        }
        yield current == OrderStatus.PLACED
            || (actor.role() != Role.CUSTOMER && current == OrderStatus.ACCEPTED);
      }
      case PLACED -> false;
    };
  }
}
