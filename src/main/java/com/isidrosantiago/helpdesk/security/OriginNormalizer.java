package com.isidrosantiago.helpdesk.security;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * The one definition of "the same origin", shared by the CORS configuration and {@link
 * OriginVerificationFilter} so the two checks cannot drift apart. It matches Spring's {@code
 * CorsConfiguration}: surrounding whitespace and one trailing slash are ignored, and case is
 * ignored.
 */
final class OriginNormalizer {

  private OriginNormalizer() {}

  static String normalize(String origin) {
    String trimmed = origin.trim();
    if (trimmed.endsWith("/")) {
      trimmed = trimmed.substring(0, trimmed.length() - 1);
    }
    return trimmed.toLowerCase(Locale.ROOT);
  }

  /** Normalizes every configured origin and drops blank entries. */
  static List<String> normalizeAll(Collection<String> origins) {
    return origins.stream().filter(o -> !o.isBlank()).map(OriginNormalizer::normalize).toList();
  }
}
