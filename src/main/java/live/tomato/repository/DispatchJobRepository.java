package live.tomato.repository;

import java.util.Optional;
import java.util.UUID;
import live.tomato.entity.DispatchJob;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface DispatchJobRepository extends JpaRepository<DispatchJob, UUID> {

  @Query(
      value =
          "select order_id from dispatch_jobs where run_at<=now() order by run_at limit 1 for"
              + " update skip locked",
      nativeQuery = true)
  Optional<UUID> lockNextDueOrder();

  @Query(
      value =
          """
          select j.order_id from dispatch_jobs j join offers f on f.order_id=j.order_id
          where f.id=:offerId and f.rider_id=:riderId and f.state='OPEN' for update of j
          """,
      nativeQuery = true)
  Optional<UUID> lockJobForOffer(UUID offerId, UUID riderId);

  @Modifying
  @Query(
      value =
          "update dispatch_jobs set run_at=clock_timestamp()+interval '2 seconds' where"
              + " order_id=:orderId",
      nativeQuery = true)
  int scheduleRetry(UUID orderId);

  @Modifying
  @Query(
      "update DispatchJob j set j.runAt=(select f.expiresAt from Offer f where f.orderId=:orderId"
          + " and f.state=live.tomato.enums.OfferState.OPEN) where j.orderId=:orderId")
  int scheduleExpiry(UUID orderId);
}
