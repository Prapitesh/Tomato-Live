package live.tomato.security;

import java.time.Instant;
import java.util.UUID;
import live.tomato.enums.Role;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

@Component
public class JwtTokenProvider {
  private final JwtEncoder encoder;

  public JwtTokenProvider(JwtEncoder encoder) {
    this.encoder = encoder;
  }

  public String issue(UUID id, Role role) {
    var now = Instant.now();
    var claims =
        JwtClaimsSet.builder()
            .subject(id.toString())
            .claim("role", role.claim())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(86400))
            .build();
    return encoder
        .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
        .getTokenValue();
  }
}
