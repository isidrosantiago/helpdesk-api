package com.isidrosantiago.helpdesk.config;

import com.isidrosantiago.helpdesk.constants.AppConstants;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** JWT settings (JWT_SECRET, JWT_EXPIRATION). A missing or short secret stops startup. */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "helpdesk.security.jwt")
public class JwtProperties {

  /** HMAC signing secret, read as UTF-8 bytes. */
  @NotBlank(message = "JWT secret (JWT_SECRET) is required")
  private String secret;

  private Duration expiration = Duration.ofHours(1);

  private String issuer = AppConstants.Jwt.DEFAULT_ISSUER;

  @AssertTrue(message = "JWT expiration (JWT_EXPIRATION) must be at least 1 second")
  public boolean isExpirationLongEnough() {
    return expiration == null || expiration.compareTo(AppConstants.Jwt.MIN_EXPIRATION) >= 0;
  }

  @AssertTrue(message = "JWT secret (JWT_SECRET) must be at least 32 bytes long")
  public boolean isSecretLongEnough() {
    // A missing secret is reported by @NotBlank; do not report it twice.
    return secret == null
        || secret.isBlank()
        || secret.getBytes(StandardCharsets.UTF_8).length >= AppConstants.Jwt.MIN_SECRET_BYTES;
  }
}
