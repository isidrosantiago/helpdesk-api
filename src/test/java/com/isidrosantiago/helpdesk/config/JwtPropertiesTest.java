package com.isidrosantiago.helpdesk.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class JwtPropertiesTest {

  private static final String SECRET_32_BYTES = "0123456789abcdef0123456789abcdef";

  @Configuration
  @EnableConfigurationProperties(JwtProperties.class)
  static class Config {}

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner().withUserConfiguration(Config.class);

  @Test
  void bindsASecretOfAtLeast32BytesWithDefaults() {
    runner
        .withPropertyValues("helpdesk.security.jwt.secret=" + SECRET_32_BYTES)
        .run(
            context -> {
              JwtProperties properties = context.getBean(JwtProperties.class);
              assertThat(properties.getSecret()).isEqualTo(SECRET_32_BYTES);
              assertThat(properties.getExpiration()).isEqualTo(Duration.ofHours(1));
              assertThat(properties.getIssuer()).isEqualTo("helpdesk-api");
            });
  }

  @Test
  void bindsExpirationAndIssuerOverrides() {
    runner
        .withPropertyValues(
            "helpdesk.security.jwt.secret=" + SECRET_32_BYTES,
            "helpdesk.security.jwt.expiration=30m",
            "helpdesk.security.jwt.issuer=other")
        .run(
            context -> {
              JwtProperties properties = context.getBean(JwtProperties.class);
              assertThat(properties.getExpiration()).isEqualTo(Duration.ofMinutes(30));
              assertThat(properties.getIssuer()).isEqualTo("other");
            });
  }

  @Test
  void acceptsTheMinimumExpirationOfOneSecond() {
    runner
        .withPropertyValues(
            "helpdesk.security.jwt.secret=" + SECRET_32_BYTES,
            "helpdesk.security.jwt.expiration=1s")
        .run(
            context ->
                assertThat(context.getBean(JwtProperties.class).getExpiration())
                    .isEqualTo(Duration.ofSeconds(1)));
  }

  @ParameterizedTest
  @ValueSource(strings = {"0", "0s", "-1h", "-1s", "500ms", "999ms"})
  void rejectsAnExpirationShorterThanOneSecond(String expiration) {
    runner
        .withPropertyValues(
            "helpdesk.security.jwt.secret=" + SECRET_32_BYTES,
            "helpdesk.security.jwt.expiration=" + expiration)
        .run(
            context -> {
              assertThat(context).hasFailed();
              assertThat(context.getStartupFailure())
                  .hasStackTraceContaining("JWT_EXPIRATION")
                  .hasStackTraceContaining("1 second");
            });
  }

  @Test
  void rejectsASecretShorterThan32Bytes() {
    runner
        .withPropertyValues("helpdesk.security.jwt.secret=" + SECRET_32_BYTES.substring(1))
        .run(context -> assertThat(context).hasFailed());
  }

  @Test
  void countsBytesNotCharacters() {
    // 16 two-byte characters are 32 bytes in UTF-8.
    runner
        .withPropertyValues("helpdesk.security.jwt.secret=" + "é".repeat(16))
        .run(context -> assertThat(context).hasNotFailed());
  }

  @Test
  void rejectsAMissingOrBlankSecret() {
    runner.run(context -> assertThat(context).hasFailed());
    runner
        .withPropertyValues("helpdesk.security.jwt.secret=")
        .run(context -> assertThat(context).hasFailed());
  }

  @Test
  void failureMessageNamesTheSecretSetting() {
    runner
        .withPropertyValues("helpdesk.security.jwt.secret=short")
        .run(
            context ->
                assertThat(context.getStartupFailure())
                    .hasStackTraceContaining("secret")
                    .hasStackTraceContaining("32"));
  }
}
