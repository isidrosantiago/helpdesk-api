package com.isidrosantiago.helpdesk;

import java.time.Duration;
import java.time.Instant;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

/** Builds tokens with arbitrary times, signed with the application's own encoder. */
public final class TestTokens {

  private TestTokens() {}

  public static String signed(
      JwtEncoder encoder, Long userId, String role, Instant issuedAt, Duration lifetime) {
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer("helpdesk-api")
            .subject(String.valueOf(userId))
            .claim("role", role)
            .issuedAt(issuedAt)
            .expiresAt(issuedAt.plus(lifetime))
            .build();
    return encoder
        .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
        .getTokenValue();
  }

  /** A token that expired one hour ago. */
  public static String expired(JwtEncoder encoder, Long userId, String role) {
    return signed(
        encoder, userId, role, Instant.now().minus(Duration.ofHours(2)), Duration.ofHours(1));
  }
}
