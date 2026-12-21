package live.tomato.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.UUID;
import live.tomato.enums.StopType;

public record RouteStop(
    StopType type, Position position, @JsonProperty("order_ids") List<UUID> orderIds) {}
