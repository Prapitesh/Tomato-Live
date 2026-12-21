package live.tomato.controller;

import java.util.UUID;
import live.tomato.security.AuthenticatedActor;
import live.tomato.service.TrackingService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/orders")
public class TrackingController {
  private final TrackingService trackingService;

  public TrackingController(TrackingService trackingService) {
    this.trackingService = trackingService;
  }

  @GetMapping(value = "/{id}/track", produces = "text/event-stream")
  public SseEmitter trackOrder(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    return trackingService.subscribe(AuthenticatedActor.from(jwt), id);
  }
}
