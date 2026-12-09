package com.isidrosantiago.helpdesk.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.isidrosantiago.helpdesk.TestSettings;
import com.isidrosantiago.helpdesk.config.JwtConfig;
import com.isidrosantiago.helpdesk.config.JwtProperties;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.entities.User;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;

class TokenManagerTest {

  private final JwtProperties properties = new JwtProperties();
  private final JwtConfig config = new JwtConfig();

  private TokenManager managerWith(Duration lifetime, Clock clock) {
    properties.setSecret(TestSettings.JWT_SECRET);
    properties.setExpiration(lifetime);
    JwtEncoder encoder = config.jwtEncoder(properties);
    return new TokenManager(encoder, properties, clock);
  }

  private JwtDecoder decoder() {
    return config.jwtDecoder(properties, Clock.systemUTC());
  }

  private static User user(Long id, Role role) {
    return User.builder().id(id).email("a@example.com").role(role).active(true).build();
  }

  @Test
  void issuedTokenDecodesWithTheExpectedClaims() {
    Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    TokenManager manager = managerWith(Duration.ofHours(1), Clock.fixed(now, ZoneOffset.UTC));

    IssuedToken issued = manager.issue(user(42L, Role.AGENT));
    Jwt jwt = decoder().decode(issued.token());

    assertThat(jwt.getSubject()).isEqualTo("42");
    assertThat(jwt.<String>getClaim("role")).isEqualTo("AGENT");
    assertThat(jwt.getClaimAsString("iss")).isEqualTo("helpdesk-api");
    assertThat(jwt.getIssuedAt()).isEqualTo(now);
    assertThat(jwt.getExpiresAt()).isEqualTo(now.plus(Duration.ofHours(1)));
  }

  @Test
  void tokenCarriesNoPersonalData() {
    TokenManager manager = managerWith(Duration.ofHours(1), Clock.systemUTC());

    Jwt jwt = decoder().decode(manager.issue(user(1L, Role.CLIENT)).token());

    assertThat(jwt.getClaims()).doesNotContainKeys("email", "name");
  }

  @Test
  void expiresInMatchesTheConfiguredLifetime() {
    assertThat(
            managerWith(Duration.ofMinutes(30), Clock.systemUTC())
                .issue(user(1L, Role.CLIENT))
                .expiresIn())
        .isEqualTo(1800);
    assertThat(
            managerWith(Duration.ofHours(1), Clock.systemUTC())
                .issue(user(1L, Role.CLIENT))
                .expiresIn())
        .isEqualTo(3600);
  }

  @Test
  void decoderRejectsAnExpiredToken() {
    Instant longAgo = Instant.now().minus(Duration.ofDays(1));
    TokenManager manager = managerWith(Duration.ofHours(1), Clock.fixed(longAgo, ZoneOffset.UTC));

    String token = manager.issue(user(1L, Role.CLIENT)).token();

    assertThatThrownBy(() -> decoder().decode(token)).isInstanceOf(BadJwtException.class);
  }

  @Test
  void decoderRejectsATokenSignedWithAnotherSecret() {
    TokenManager manager = managerWith(Duration.ofHours(1), Clock.systemUTC());
    String token = manager.issue(user(1L, Role.CLIENT)).token();
    JwtProperties other = new JwtProperties();
    other.setSecret("another-test-only-secret-with-at-least-32-bytes");

    assertThatThrownBy(() -> config.jwtDecoder(other, Clock.systemUTC()).decode(token))
        .isInstanceOf(BadJwtException.class);
  }

  @Test
  void decoderRejectsATokenFromAnotherIssuer() {
    TokenManager manager = managerWith(Duration.ofHours(1), Clock.systemUTC());
    String token = manager.issue(user(1L, Role.CLIENT)).token();
    properties.setIssuer("someone-else");

    assertThatThrownBy(() -> decoder().decode(token)).isInstanceOf(BadJwtException.class);
  }

  @Test
  void decoderRejectsATamperedPayload() {
    TokenManager manager = managerWith(Duration.ofHours(1), Clock.systemUTC());
    String[] parts = manager.issue(user(1L, Role.CLIENT)).token().split("\\.");
    String forgedPayload =
        java.util.Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(
                ("{\"sub\":\"2\",\"role\":\"ADMIN\",\"iss\":\"helpdesk-api\",\"exp\":"
                        + Instant.now().plusSeconds(3600).getEpochSecond()
                        + "}")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    String tampered = parts[0] + "." + forgedPayload + "." + parts[2];

    assertThatThrownBy(() -> decoder().decode(tampered)).isInstanceOf(BadJwtException.class);
  }
}
