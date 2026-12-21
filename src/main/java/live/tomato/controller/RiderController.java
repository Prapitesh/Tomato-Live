package live.tomato.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import live.tomato.dto.AssignmentResponse;
import live.tomato.dto.DeliveryRoute;
import live.tomato.dto.LocationResponse;
import live.tomato.dto.OffersResponse;
import live.tomato.dto.Position;
import live.tomato.security.AuthenticatedActor;
import live.tomato.service.RiderService;
import live.tomato.service.RouteService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/riders/{id}")
public class RiderController {
  private final RiderService riderService;

  private final RouteService routeService;

  @GetMapping("/route")
  public List<DeliveryRoute> getRoute(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    return routeService.routes(AuthenticatedActor.from(jwt), id);
  }

  public RiderController(RiderService riderService, RouteService routeService) {
    this.routeService = routeService;
    this.riderService = riderService;
  }

  @PostMapping("/location")
  public LocationResponse updateLocation(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody Position position) {
    return riderService.updateLocation(AuthenticatedActor.from(jwt), id, position);
  }

  @GetMapping("/offers")
  public OffersResponse getOffers(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    return riderService.getOffers(AuthenticatedActor.from(jwt), id);
  }

  @PostMapping("/offers/{offerId}/accept")
  public AssignmentResponse acceptOffer(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID offerId) {
    return riderService.acceptOffer(AuthenticatedActor.from(jwt), id, offerId);
  }
}
