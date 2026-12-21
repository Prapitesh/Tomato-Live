package live.tomato.service;

import static org.springframework.http.HttpStatus.CONFLICT;

import java.util.List;
import java.util.UUID;
import live.tomato.dto.AssignmentResponse;
import live.tomato.dto.LocationResponse;
import live.tomato.dto.OffersResponse;
import live.tomato.dto.Position;
import live.tomato.enums.OrderStatus;
import live.tomato.enums.Role;
import live.tomato.mapper.OfferMapper;
import live.tomato.repository.ActorRepository;
import live.tomato.repository.DispatchJobRepository;
import live.tomato.repository.OfferRepository;
import live.tomato.repository.OrderRepository;
import live.tomato.repository.RiderLocationRepository;
import live.tomato.security.AuthenticatedActor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RiderService {
  private final LocationRateLimiter limiter;
  private final RiderLocationRepository riderLocationRepository;
  private final DispatchJobRepository dispatchJobRepository;
  private final OfferRepository offerRepository;
  private final ActorRepository actorRepository;
  private final OrderRepository orderRepository;
  private final OfferMapper offerMapper;

  public RiderService(
      LocationRateLimiter limiter,
      RiderLocationRepository riderLocationRepository,
      DispatchJobRepository dispatchJobRepository,
      OfferRepository offerRepository,
      ActorRepository actorRepository,
      OrderRepository orderRepository,
      OfferMapper offerMapper) {
    this.limiter = limiter;
    this.riderLocationRepository = riderLocationRepository;
    this.dispatchJobRepository = dispatchJobRepository;
    this.offerRepository = offerRepository;
    this.actorRepository = actorRepository;
    this.orderRepository = orderRepository;
    this.offerMapper = offerMapper;
  }

  @Transactional
  public LocationResponse updateLocation(
      AuthenticatedActor actor, UUID riderId, Position position) {
    actor.requireOwner(Role.RIDER, riderId);
    limiter.check(riderId);
    riderLocationRepository.upsert(riderId, position.lat(), position.lng());
    return new LocationResponse(true);
  }

  public OffersResponse getOffers(AuthenticatedActor actor, UUID riderId) {
    actor.requireOwner(Role.RIDER, riderId);
    return new OffersResponse(
        offerRepository.findOpenOffers(riderId).stream().map(offerMapper::toResponse).toList());
  }

  @Transactional
  public AssignmentResponse acceptOffer(AuthenticatedActor actor, UUID riderId, UUID offerId) {
    actor.requireOwner(Role.RIDER, riderId);
    // Lock the job before the rider so the timeout worker and concurrent accepts serialize.
    UUID orderId =
        dispatchJobRepository
            .lockJobForOffer(offerId, riderId)
            .orElseThrow(() -> new ResponseStatusException(CONFLICT, "Offer unavailable"));
    int capacity =
        actorRepository
            .lockById(riderId)
            .orElseThrow(() -> new ResponseStatusException(CONFLICT, "Unknown rider"))
            .getCapacity();
    // A separate READ COMMITTED statement sees assignments committed while waiting.
    if (orderRepository.countByRiderIdAndStatusIn(
                riderId, List.of(OrderStatus.READY, OrderStatus.PICKED_UP))
            >= capacity
        || offerRepository.acceptIfAvailable(offerId, riderId) != 1)
      throw new ResponseStatusException(CONFLICT, "Expired, offline or at capacity");
    var order =
        orderRepository
            .lockById(orderId)
            .orElseThrow(() -> new ResponseStatusException(CONFLICT, "Order missing"));
    if (order.getRiderId() != null || order.getStatus() != OrderStatus.READY)
      throw new ResponseStatusException(CONFLICT, "Already assigned");
    order.assignRider(riderId);
    dispatchJobRepository.removeAssignedJob(orderId);
    return new AssignmentResponse(orderId, riderId);
  }
}
