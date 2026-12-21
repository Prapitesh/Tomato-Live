package live.tomato.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

public record ActorResponse(
    UUID id, String token, @JsonInclude(JsonInclude.Include.NON_NULL) Integer capacity) {}
