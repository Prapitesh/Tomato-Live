package live.tomato.service;

import java.util.ArrayDeque;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import live.tomato.exception.LocationLimitException;
import org.springframework.stereotype.Service;

// Single-instance sliding window. Each rider has a separate, bounded history.
@Service
public class LocationRateLimiter {
  private static final int LIMIT = 6;
  private static final long WINDOW = TimeUnit.SECONDS.toNanos(20);
  private final ConcurrentHashMap<UUID, ArrayDeque<Long>> windows = new ConcurrentHashMap<>();
  private final LongSupplier clock;

  public LocationRateLimiter() {
    this(System::nanoTime);
  }

  LocationRateLimiter(LongSupplier clock) {
    this.clock = clock;
  }

  public void check(UUID riderId) {
    windows.compute(
        riderId,
        (id, previous) -> {
          long now = clock.getAsLong();
          var times = previous == null ? new ArrayDeque<Long>() : previous;
          while (!times.isEmpty() && now - times.getFirst() >= WINDOW) times.removeFirst();
          if (times.size() == LIMIT) {
            long remaining = WINDOW - (now - times.getFirst());
            throw new LocationLimitException(
                1 + (remaining - 1) / 1_000_000_000L);
          }
          times.addLast(now);
          return times;
        });
  }

  public void discardIdleRiders() {
    long now = clock.getAsLong();
    windows.forEach(
        (id, ignored) ->
            windows.computeIfPresent(
                id, (key, times) -> now - times.getLast() >= WINDOW ? null : times));
  }
}
