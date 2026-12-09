package com.isidrosantiago.helpdesk.config;

import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Exact frontend origins allowed to call the API from a browser (CORS_ALLOWED_ORIGINS). */
@Getter
@Setter
@ConfigurationProperties(prefix = "helpdesk.security.cors")
public class CorsProperties {

  /**
   * Exact origins such as {@code https://app.example.com}, compared ignoring case and a trailing
   * slash. Empty means no browser can make state-changing calls.
   */
  private List<String> allowedOrigins = new ArrayList<>();
}
