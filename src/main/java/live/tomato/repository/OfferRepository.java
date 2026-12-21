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

  @Modifying
  @Query(
      value = "insert into offers(order_id,rider_id) values(:orderId,:riderId)",
      nativeQuery = true)
  int createOffer(UUID orderId, UUID riderId);

  @Modifying
  @Query(
      value =
          """
          update offers set state='ACCEPTED' where id=:offerId and rider_id=:riderId
           and state='OPEN' and expires_at>clock_timestamp()
           and exists(select 1 from rider_locations where rider_id=:riderId and seen_at>clock_timestamp()-interval '60 seconds')
          """,
      nativeQuery = true)
  int acceptIfAvailable(UUID offerId, UUID riderId);

  @Query(
      "select f from Offer f where f.riderId=:riderId and f.state=live.tomato.enums.OfferState.OPEN"
          + " and f.expiresAt>current_timestamp")
  List<Offer> findOpenOffers(UUID riderId);
}
