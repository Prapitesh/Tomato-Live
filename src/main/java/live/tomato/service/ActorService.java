package live.tomato.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import live.tomato.dto.ActorResponse;
import live.tomato.dto.ActorsResponse;
import live.tomato.dto.CreateActorsRequest;
import live.tomato.dto.Position;
import live.tomato.entity.Actor;
import live.tomato.enums.Role;
import live.tomato.repository.ActorRepository;
import live.tomato.repository.RiderLocationRepository;
import live.tomato.security.JwtTokenProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ActorService {
  private final ActorRepository actorRepository;
  private final RiderLocationRepository riderLocationRepository;
  private final JwtTokenProvider tokenProvider;

  public ActorService(
      ActorRepository actorRepository,
      RiderLocationRepository riderLocationRepository,
      JwtTokenProvider tokenProvider) {
    this.actorRepository = actorRepository;
    this.riderLocationRepository = riderLocationRepository;
    this.tokenProvider = tokenProvider;
  }

  @Transactional
  public ActorsResponse createActors(CreateActorsRequest request) {
    return new ActorsResponse(
        createGroup(Role.RIDER, request.riders(), request.near(), request.riderCapacity()),
        createGroup(Role.RESTAURANT, request.restaurants(), request.near(), 0),
        createGroup(Role.CUSTOMER, request.customers(), request.near(), 0));
  }

  private List<ActorResponse> createGroup(Role role, int count, Position position, int capacity) {
    var actors = new ArrayList<ActorResponse>();
    for (int i = 0; i < count; i++) {
      UUID id =
          actorRepository.save(new Actor(role, position.lat(), position.lng(), capacity)).getId();
      if (role == Role.RIDER) riderLocationRepository.upsert(id, position.lat(), position.lng());
      actors.add(
          new ActorResponse(
              id, tokenProvider.issue(id, role), role == Role.RIDER ? capacity : null));
    }
    return actors;
  }
}
