package com.isidrosantiago.helpdesk.security;

import com.isidrosantiago.helpdesk.config.AuthCookieProperties;
import com.isidrosantiago.helpdesk.constants.AppConstants;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Builds the auth cookie set at login and the one that clears it at logout. Both share every
 * attribute except the value and lifetime, because a browser only deletes a cookie when name, path
 * and domain match.
 */
@Component
@RequiredArgsConstructor
public class AuthCookieFactory {

  private final AuthCookieProperties properties;

  public ResponseCookie create(String token, long maxAgeSeconds) {
    return build(token, Duration.ofSeconds(maxAgeSeconds));
  }

  public ResponseCookie expire() {
    return build("", Duration.ZERO);
  }

  private ResponseCookie build(String value, Duration maxAge) {
    ResponseCookie.ResponseCookieBuilder builder =
        ResponseCookie.from(AppConstants.Cookie.NAME, value)
            .httpOnly(true)
            .secure(properties.isSecure())
            .sameSite(AppConstants.Cookie.SAME_SITE)
            .path(AppConstants.Cookie.PATH)
            .maxAge(maxAge);
    if (StringUtils.hasText(properties.getDomain())) {
      builder.domain(properties.getDomain());
    }
    return builder.build();
  }
}
