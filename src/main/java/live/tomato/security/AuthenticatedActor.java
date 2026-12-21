package live.tomato.security;

import static org.springframework.http.HttpStatus.FORBIDDEN;

import java.util.Locale;
import java.util.UUID;
import live.tomato.enums.Role;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

public record AuthenticatedActor(UUID id, Role role) {
  public static AuthenticatedActor from(Jwt jwt) {
    return new AuthenticatedActor(
        UUID.fromString(jwt.getSubject()),
        Role.valueOf(jwt.getClaimAsString("role").toUpperCase(Locale.ROOT)));
  }

  public void requireRole(Role expected) {
    if (role != expected) throw new ResponseStatusException(FORBIDDEN, "Access denied");
  }

  public void requireOwner(Role expected, UUID ownerId) {
    requireRole(expected);
    if (!id.equals(ownerId)) throw new ResponseStatusException(FORBIDDEN, "Access denied");
  }
}
