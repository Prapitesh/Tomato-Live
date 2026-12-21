package live.tomato.scheduler;

import live.tomato.service.TrackingService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class TrackingPublisher {
  private final TrackingService trackingService;

  public TrackingPublisher(TrackingService trackingService) {
    this.trackingService = trackingService;
  }

  @Scheduled(fixedDelay = 2000)
  public void publish() {
    trackingService.publishUpdates();
  }
}
