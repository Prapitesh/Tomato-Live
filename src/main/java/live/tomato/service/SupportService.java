package live.tomato.service;

import java.util.Locale;
import java.util.UUID;
import live.tomato.dto.SupportRequest;
import live.tomato.dto.SupportResponse;
import live.tomato.dto.TrackingResponse;
import live.tomato.enums.DelayReason;
import live.tomato.enums.Role;
import live.tomato.security.AuthenticatedActor;
import org.springframework.stereotype.Service;

@Service
public class SupportService {
  private final OrderService orderService;
  private final TrackingService trackingService;

  public SupportService(OrderService orderService, TrackingService trackingService) {
    this.orderService = orderService;
    this.trackingService = trackingService;
  }

  public SupportResponse ask(AuthenticatedActor actor, SupportRequest request) {
    if (actor.role() != Role.ADMIN) actor.requireRole(Role.CUSTOMER);
    orderService.getOrder(actor, request.orderId());
    TrackingResponse facts = orderTool(request.orderId());
    DelayReason reason = delayTool(facts);
    String answer = "Order status is " + facts.status() + ". ";
    if (facts.lat() != null)
      answer += "Last reported rider position is " + facts.lat() + ", " + facts.lng() + ". ";
    if (facts.etaMinutes() != null) answer += "ETA " + facts.etaMinutes() + " minutes. ";
    if (request.question().toLowerCase(Locale.ROOT).matches("(?s).*(why|late|delay).*"))
      answer +=
          switch (reason) {
            case AWAITING_PAYMENT -> "Payment has not been confirmed.";
            case AWAITING_RESTAURANT -> "Waiting for restaurant acceptance.";
            case LONG_PREPARATION, PREPARING -> "The restaurant has not marked the food ready.";
            case AWAITING_RIDER -> "No rider has accepted yet.";
            case RIDER_OFFLINE -> "The rider has not sent a location in the last minute.";
            default -> "No specific cause of delay is confirmed.";
          };
    return new SupportResponse(answer, reason, facts);
  }

  private TrackingResponse orderTool(UUID orderId) {
    return trackingService.getSnapshot(orderId);
  }

  private DelayReason delayTool(TrackingResponse facts) {
    return switch (facts.status()) {
      case PLACED -> facts.paid() ? DelayReason.AWAITING_RESTAURANT : DelayReason.AWAITING_PAYMENT;
      case ACCEPTED ->
          facts.stageSeconds() > 1200 ? DelayReason.LONG_PREPARATION : DelayReason.PREPARING;
      case READY, PICKED_UP -> {
        if (facts.riderId() == null) yield DelayReason.AWAITING_RIDER;
        if (!Boolean.TRUE.equals(facts.online())) yield DelayReason.RIDER_OFFLINE;
        yield facts.stageSeconds() > 1800 ? DelayReason.LONG_STAGE : DelayReason.NO_CONFIRMED_DELAY;
      }
      case DELIVERED, CANCELLED -> DelayReason.FINISHED;
    };
  }
}
