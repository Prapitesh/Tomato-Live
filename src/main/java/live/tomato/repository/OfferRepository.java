package live.tomato.repository;

import java.util.List;
import java.util.UUID;
import live.tomato.entity.Offer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface OfferRepository extends JpaRepository<Offer, UUID> {

  @Modifying
  @Query(
      value =
          "update offers set state='EXPIRED' where order_id=:orderId and state='OPEN' and"
              + " expires_at<=clock_timestamp()",
      nativeQuery = true)
  int expireOffers(UUID orderId);

  @Query(
      "select f from Offer f where f.riderId=:riderId and f.state=live.tomato.enums.OfferState.OPEN"
          + " and f.expiresAt>current_timestamp")
  List<Offer> findOpenOffers(UUID riderId);
}
