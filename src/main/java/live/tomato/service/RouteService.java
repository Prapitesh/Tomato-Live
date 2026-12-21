package live.tomato.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import live.tomato.dto.DeliveryRoute;
import live.tomato.dto.Position;
import live.tomato.dto.RouteStop;
import live.tomato.enums.Role;
import live.tomato.enums.StopType;
import live.tomato.repository.OrderRepository;
import live.tomato.repository.projection.RouteOrder;
import live.tomato.security.AuthenticatedActor;
import org.springframework.stereotype.Service;

@Service
public class RouteService {
  private final OrderRepository orders;

  public RouteService(OrderRepository orders) {
    this.orders = orders;
  }

  public List<DeliveryRoute> routes(AuthenticatedActor actor, UUID riderId) {
    actor.requireOwner(Role.RIDER, riderId);
    var pending = new ArrayList<>(orders.findRouteOrders(riderId));
    List<DeliveryRoute> routes = new ArrayList<>();
    while (!pending.isEmpty()) {
      RouteOrder first = pending.removeFirst();
      var group = new ArrayList<>(List.of(first));
      pending.stream()
          .filter(next -> next.getShopId().equals(first.getShopId()))
          .filter(next -> km(drop(first), drop(next)) <= 1.0)
          .min(Comparator.comparingDouble(next -> km(drop(first), drop(next))))
          .ifPresent(group::add);
      if (group.size() == 2) pending.remove(group.getLast());
      Position pickup = new Position(first.getPickupLat(), first.getPickupLng());
      // For two drops the connecting leg is identical in both directions.
      group.sort(Comparator.comparingDouble(order -> km(pickup, drop(order))));
      List<RouteStop> stops = new ArrayList<>();
      var ready =
          group.stream()
              .filter(o -> "READY".equals(o.getStatus()))
              .map(RouteOrder::getOrderId)
              .toList();
      if (!ready.isEmpty()) stops.add(new RouteStop(StopType.PICKUP, pickup, ready));
      for (var order : group)
        stops.add(new RouteStop(StopType.DROP_OFF, drop(order), List.of(order.getOrderId())));
      routes.add(new DeliveryRoute(group.size() == 2, stops));
    }
    return routes;
  }

  private Position drop(RouteOrder o) {
    return new Position(o.getDropLat(), o.getDropLng());
  }

  private double km(Position from, Position to) {
    double lat = Math.sin(Math.toRadians(to.lat() - from.lat()) / 2);
    double lng = Math.sin(Math.toRadians(to.lng() - from.lng()) / 2);
    double h =
        lat * lat
            + Math.cos(Math.toRadians(from.lat())) * Math.cos(Math.toRadians(to.lat())) * lng * lng;
    return 12742 * Math.asin(Math.sqrt(Math.min(1, h)));
  }
}
