package live.tomato.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record CreateActorsRequest(
    @Min(0) @Max(500) int riders,
    @Min(0) @Max(500) int restaurants,
    @Min(0) @Max(500) int customers,
    @Valid @NotNull Position near,
    @JsonProperty("rider_capacity") @Min(1) @Max(10) int riderCapacity) {}
