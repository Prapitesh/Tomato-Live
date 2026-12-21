package live.tomato.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import live.tomato.enums.DelayReason;

public record SupportResponse(
    String answer, @JsonProperty("delay_reason") DelayReason delayReason, TrackingResponse facts) {}
