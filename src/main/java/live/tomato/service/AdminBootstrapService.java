package live.tomato.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import live.tomato.dto.ActorResponse;
import live.tomato.entity.Actor;
import live.tomato.enums.Role;
import live.tomato.repository.ActorRepository;
import live.tomato.security.JwtTokenProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminBootstrapService {
  private final ActorRepository actorRepository;
  private final JwtTokenProvider tokenProvider;
  private final String bootstrapSecret;

  public AdminBootstrapService(
      ActorRepository actorRepository,
      JwtTokenProvider tokenProvider,
      @Value("${tomato.admin.bootstrap-secret:}") String bootstrapSecret) {
    this.actorRepository = actorRepository;
    this.tokenProvider = tokenProvider;
    this.bootstrapSecret = bootstrapSecret;
  }

  @Transactional
  public ActorResponse createFirstAdmin(String suppliedSecret) {
    if (bootstrapSecret == null
        || bootstrapSecret.length() < 32
        || suppliedSecret == null
        || !MessageDigest.isEqual(
            bootstrapSecret.getBytes(StandardCharsets.UTF_8),
            suppliedSecret.getBytes(StandardCharsets.UTF_8))) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid bootstrap credential");
    }

    // Serialize bootstrap attempts across application instances, not just threads in one JVM.
    actorRepository.lockAdminBootstrap();
    if (actorRepository.adminExists()) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Admin is already provisioned");
    }

    Actor admin = actorRepository.saveAndFlush(new Actor(Role.ADMIN, 0, 0, 0));
    return new ActorResponse(admin.getId(), tokenProvider.issue(admin.getId(), Role.ADMIN), null);
  }
}
