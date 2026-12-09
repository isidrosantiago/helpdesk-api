package com.isidrosantiago.helpdesk.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Auth cookie settings (AUTH_COOKIE_DOMAIN, AUTH_COOKIE_SECURE). */
@Getter
@Setter
@ConfigurationProperties(prefix = "helpdesk.security.cookie")
public class AuthCookieProperties {

  /** Cookie domain; empty means a host-only cookie. */
  private String domain;

  /** Adds the Secure attribute. Disable only for plain-HTTP local development. */
  private boolean secure = true;
}
