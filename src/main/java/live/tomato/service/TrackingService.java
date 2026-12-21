package live.tomato.service;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import live.tomato.dto.TrackingResponse;
import live.tomato.enums.Role;
import live.tomato.mapper.TrackingMapper;
import live.tomato.repository.OrderRepository;
import live.tomato.security.AuthenticatedActor;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class TrackingService {
  private final OrderRepository orderRepository;
  private final TrackingMapper trackingMapper;
  private final OrderService orderService;

  public TrackingService(
      OrderService orderService, OrderRepository orderRepository, TrackingMapper trackingMapper) {
    this.orderService = orderService;
    this.orderRepository = orderRepository;
    this.trackingMapper = trackingMapper;
  }

  private final Map<UUID, Set<SseEmitter>> streams = new ConcurrentHashMap<>();

  public SseEmitter subscribe(AuthenticatedActor actor, UUID id) {
    actor.requireRole(Role.CUSTOMER);
    orderService.getOrder(actor, id);
    var stream = new SseEmitter(600000L);
    streams.compute(
        id,
        (key, existing) -> {
          Set<SseEmitter> group = existing == null ? ConcurrentHashMap.newKeySet() : existing;
          group.add(stream);
          return group;
        });
    stream.onCompletion(
        () ->
            streams.computeIfPresent(
                id,
                (key, group) -> {
                  group.remove(stream);
                  return group.isEmpty() ? null : group;
                }));
    stream.onTimeout(stream::complete);
    stream.onError(
        error ->
            streams.computeIfPresent(
                id,
                (key, group) -> {
                  group.remove(stream);
                  return group.isEmpty() ? null : group;
                }));
    return stream;
  }

  public TrackingResponse getSnapshot(UUID id) {
    return trackingMapper.toResponse(orderRepository.getSnapshot(id));
  }

  public void publishUpdates() {
    streams.forEach(
        (id, group) -> {
          var data = getSnapshot(id);
          for (var stream : group) {
            try {
              stream.send(SseEmitter.event().name("tracking").data(data));
            } catch (java.io.IOException | IllegalStateException ex) {
              streams.computeIfPresent(
                  id,
                  (key, current) -> {
                    current.remove(stream);
                    return current.isEmpty() ? null : current;
                  });
            }
          }
        });
  }
}
