package com.isidrosantiago.helpdesk.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.isidrosantiago.helpdesk.TestSettings;
import com.isidrosantiago.helpdesk.TestTokens;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;

/** The decoder checks expiry against the application clock, with no clock skew. */
class JwtConfigTest {

  private static final Instant NOW = Instant.parse("2026-12-08T12:00:00Z");

  private final JwtConfig config = new JwtConfig();
  private final JwtProperties properties = new JwtProperties();
  private final JwtEncoder encoder;
  private final JwtDecoder decoder;

  JwtConfigTest() {
    properties.setSecret(TestSettings.JWT_SECRET);
    encoder = config.jwtEncoder(properties);
    decoder = config.jwtDecoder(properties, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private String tokenExpiringAt(Instant expiresAt) {
    Duration lifetime = Duration.ofHours(1);
    return TestTokens.signed(encoder, 1L, "AGENT", expiresAt.minus(lifetime), lifetime);
  }

  @Test
  void acceptsATokenThatHasNotExpiredYet() {
    assertThat(decoder.decode(tokenExpiringAt(NOW.plusSeconds(1))).getSubject()).isEqualTo("1");
  }

  @Test
  void rejectsATokenThatExpiredOneSecondAgo() {
    String token = tokenExpiringAt(NOW.minusSeconds(1));

    assertThatThrownBy(() -> decoder.decode(token))
        .isInstanceOf(JwtValidationException.class)
        .hasMessageContaining("expired");
  }
}
