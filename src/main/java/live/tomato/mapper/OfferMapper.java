package live.tomato.mapper;

import live.tomato.dto.OfferResponse;
import live.tomato.entity.Offer;
import org.springframework.stereotype.Component;

@Component
public class OfferMapper {
  public OfferResponse toResponse(Offer offer) {
    return new OfferResponse(offer.getId(), offer.getOrderId());
  }
}
