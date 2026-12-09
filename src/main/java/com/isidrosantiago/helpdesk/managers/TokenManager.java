package com.isidrosantiago.helpdesk.managers;

import com.isidrosantiago.helpdesk.config.JwtProperties;
import com.isidrosantiago.helpdesk.constants.AppConstants;
import com.isidrosantiago.helpdesk.entities.User;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

/** Issues signed access tokens. Claims: sub (user id), role, iss, iat, exp. */
@Component
@RequiredArgsConstructor
public class TokenManager {

  private final JwtEncoder jwtEncoder;
  private final JwtProperties properties;
  private final Clock clock;

  public IssuedToken issue(User user) {
    Instant now = clock.instant();
    Duration lifetime = properties.getExpiration();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer(properties.getIssuer())
            .subject(String.valueOf(user.getId()))
            .claim(AppConstants.Jwt.CLAIM_ROLE, user.getRole().name())
            .issuedAt(now)
            .expiresAt(now.plus(lifetime))
            .build();
    JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
    String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    return new IssuedToken(token, lifetime.toSeconds());
  }
}
