package live.tomato.dto;

import java.util.List;

public record ActorsResponse(
    List<ActorResponse> riders, List<ActorResponse> restaurants, List<ActorResponse> customers) {}
