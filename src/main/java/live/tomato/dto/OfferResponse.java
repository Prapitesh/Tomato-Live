package live.tomato.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.UUID;

public record OfferResponse(
    @JsonProperty("offer_id") UUID offerId, @JsonProperty("order_id") UUID orderId) {}
