package live.tomato.repository.projection;

import java.util.UUID;

public interface RouteOrder {
  UUID getOrderId();

  UUID getShopId();

  String getStatus();

  double getPickupLat();

  double getPickupLng();

  double getDropLat();

  double getDropLng();
}
