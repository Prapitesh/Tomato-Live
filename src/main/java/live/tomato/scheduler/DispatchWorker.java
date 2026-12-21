package live.tomato.scheduler;

import live.tomato.service.DispatchService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class DispatchWorker {
  private final DispatchService dispatchService;

  public DispatchWorker(DispatchService dispatchService) {
    this.dispatchService = dispatchService;
  }

  @Scheduled(fixedDelay = 150)
  public void processQueue() {
    // Each call crosses the Spring proxy and commits one job independently.
    for (int i = 0; i < 30; i++) if (!dispatchService.processNextOrder()) break;
  }
}
