package live.tomato.service;

import java.util.UUID;
import live.tomato.repository.ActorRepository;
import live.tomato.repository.DispatchJobRepository;
import live.tomato.repository.OfferRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DispatchService {
  private final DispatchJobRepository dispatchJobRepository;
  private final OfferRepository offerRepository;
  private final ActorRepository actorRepository;

  public DispatchService(
      DispatchJobRepository dispatchJobRepository,
      OfferRepository offerRepository,
      ActorRepository actorRepository) {
    this.dispatchJobRepository = dispatchJobRepository;
    this.offerRepository = offerRepository;
    this.actorRepository = actorRepository;
  }

  @Transactional
  public boolean processNextOrder() {
    var job = dispatchJobRepository.lockNextDueOrder();
    if (job.isEmpty()) return false;
    UUID orderId = job.get();
    offerRepository.expireOffers(orderId);
    var candidate = actorRepository.findNearestAvailableRider(orderId, 5.0);
    if (candidate.isEmpty() && dispatchJobRepository.isSurging(orderId)) {
      candidate = actorRepository.findNearestAvailableRider(orderId, 8.0);
    }
    if (candidate.isEmpty() || !actorRepository.hasDispatchSlot(candidate.get()))
      dispatchJobRepository.scheduleRetry(orderId);
    else {
      if (dispatchJobRepository.createOfferAndScheduleExpiry(orderId, candidate.get()) != 1)
        throw new IllegalStateException("Dispatch job disappeared while locked");
    }
    return true;
  }
}
