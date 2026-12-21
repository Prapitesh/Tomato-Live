package live.tomato.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import live.tomato.enums.Role;
import live.tomato.enums.StopType;
import live.tomato.exception.LocationLimitException;
import live.tomato.repository.ActorRepository;
import live.tomato.repository.DispatchJobRepository;
import live.tomato.repository.OfferRepository;
import live.tomato.repository.OrderRepository;
import live.tomato.repository.projection.RouteOrder;
import live.tomato.security.AuthenticatedActor;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class DispatchBonusTest {
  private final UUID rider = UUID.randomUUID();
  private final UUID shop = UUID.randomUUID();
  private final AuthenticatedActor actor = new AuthenticatedActor(rider, Role.RIDER);

  @Test
  void concurrentBurstIsIsolatedAndRecovers() {
    var now = new AtomicLong();
    var limiter = new LocationRateLimiter(now::get);
    long allowed =
        IntStream.range(0, 20)
            .parallel()
            .filter(
                i -> {
                  try {
                    limiter.check(rider);
                    return true;
                  } catch (LocationLimitException ex) {
                    assertEquals("20", ex.getHeaders().getFirst("Retry-After"));
                    return false;
                  }
                })
            .count();
    assertEquals(6, allowed);
    limiter.check(UUID.randomUUID());
    now.set(TimeUnit.SECONDS.toNanos(20));
    limiter.discardIdleRiders();
    limiter.check(rider);
  }

  @Test
  void fiveSecondPingsRemainAllowed() {
    var now = new AtomicLong();
    var limiter = new LocationRateLimiter(now::get);
    for (int i = 0; i < 100; i++) {
      limiter.check(rider);
      now.addAndGet(TimeUnit.SECONDS.toNanos(5));
    }
  }

  private RouteOrder stop(UUID restaurant, double lat, String status) {
    var o = mock(RouteOrder.class);
    when(o.getOrderId()).thenReturn(UUID.randomUUID());
    when(o.getShopId()).thenReturn(restaurant);
    when(o.getStatus()).thenReturn(status);
    when(o.getDropLat()).thenReturn(lat);
    return o;
  }

  @Test
  void samePickupAndNearestDropFirst() {
    var repo = mock(OrderRepository.class);
    var far = stop(shop, .007, "READY");
    var near = stop(shop, .001, "READY");
    when(repo.findRouteOrders(rider)).thenReturn(List.of(far, near));
    var routes = new RouteService(repo).routes(actor, rider);
    assertEquals(1, routes.size());
    var route = routes.getFirst();
    assertTrue(route.batched());
    assertEquals(3, route.stops().size());
    assertEquals(StopType.PICKUP, route.stops().getFirst().type());
    assertEquals(List.of(near.getOrderId(), far.getOrderId()), route.stops().getFirst().orderIds());
    assertEquals(List.of(near.getOrderId()), route.stops().get(1).orderIds());
    when(near.getStatus()).thenReturn("PICKED_UP");
    when(far.getStatus()).thenReturn("PICKED_UP");
    assertEquals(2, new RouteService(repo).routes(actor, rider).getFirst().stops().size());
  }

  @Test
  void separateIncompatibleOrdersAndRejectWrongRider() {
    var repo = mock(OrderRepository.class);
    var service = new RouteService(repo);
    assertThrows(ResponseStatusException.class, () -> service.routes(actor, UUID.randomUUID()));
    verifyNoInteractions(repo);
    var stops =
        List.of(
            stop(shop, 0, "READY"), stop(shop, .02, "READY"), stop(UUID.randomUUID(), 0, "READY"));
    when(repo.findRouteOrders(rider)).thenReturn(stops);
    assertEquals(3, service.routes(actor, rider).size());
  }

  @Test
  void doesNotOfferWhenRemainingSlotWasReservedAfterRanking() {
    var jobs = mock(DispatchJobRepository.class);
    var offers = mock(OfferRepository.class);
    var actors = mock(ActorRepository.class);
    var service = new DispatchService(jobs, offers, actors);
    UUID order = UUID.randomUUID();
    when(jobs.lockNextDueOrder()).thenReturn(Optional.of(order));
    when(actors.findNearestAvailableRider(order, 5)).thenReturn(Optional.of(rider));
    when(actors.hasDispatchSlot(rider)).thenReturn(false);
    assertTrue(service.processNextOrder());
    verify(jobs).scheduleRetry(order);
    verify(jobs, never()).createOfferAndScheduleExpiry(order, rider);
  }

  @Test
  void widenOnlyDuringBacklogWithNoNearbyRider() {
    var jobs = mock(DispatchJobRepository.class);
    var offers = mock(OfferRepository.class);
    var actors = mock(ActorRepository.class);
    var service = new DispatchService(jobs, offers, actors);
    UUID order = UUID.randomUUID();
    when(jobs.lockNextDueOrder()).thenReturn(Optional.of(order));
    when(jobs.isSurging(order)).thenReturn(false, true);
    when(actors.findNearestAvailableRider(order, 8)).thenReturn(Optional.of(rider));
    when(actors.hasDispatchSlot(rider)).thenReturn(true);
    when(jobs.createOfferAndScheduleExpiry(order, rider)).thenReturn(1);
    service.processNextOrder();
    verify(jobs).scheduleRetry(order);
    verify(actors, never()).findNearestAvailableRider(order, 8);
    service.processNextOrder();
    verify(jobs).createOfferAndScheduleExpiry(order, rider);
    when(actors.findNearestAvailableRider(order, 5)).thenReturn(Optional.of(rider));
    service.processNextOrder();
    verify(actors, times(1)).findNearestAvailableRider(order, 8);
  }
}
