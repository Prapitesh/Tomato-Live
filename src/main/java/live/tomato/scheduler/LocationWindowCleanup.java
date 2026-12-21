package live.tomato.scheduler;

import live.tomato.service.LocationRateLimiter;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class LocationWindowCleanup {
  private final LocationRateLimiter limiter;

  public LocationWindowCleanup(LocationRateLimiter limiter) {
    this.limiter = limiter;
  }

  @Scheduled(fixedDelay = 60000)
  public void cleanup() {
    limiter.discardIdleRiders();
  }
}
