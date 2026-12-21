package live.tomato.dto;

import java.util.List;

public record DeliveryRoute(boolean batched, List<RouteStop> stops) {}
