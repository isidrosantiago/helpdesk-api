package com.isidrosantiago.helpdesk.security;

import com.isidrosantiago.helpdesk.config.CorsProperties;
import com.isidrosantiago.helpdesk.exceptions.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * CSRF protection for cookie authentication: rejects state-changing requests whose {@code Origin}
 * header is present and not on the allowed list. Browsers always send {@code Origin} on cross-site
 * requests, so a forged request cannot omit it. Requests without it come from non-browser clients,
 * which cannot carry a victim's cookie.
 */
@Slf4j
public class OriginVerificationFilter extends OncePerRequestFilter {

  private static final Set<String> STATE_CHANGING_METHODS =
      Set.of("POST", "PUT", "PATCH", "DELETE");

  private final Set<String> allowedOrigins;
  private final ProblemResponseWriter problemWriter;

  public OriginVerificationFilter(CorsProperties properties, ProblemResponseWriter problemWriter) {
    this.allowedOrigins = Set.copyOf(OriginNormalizer.normalizeAll(properties.getAllowedOrigins()));
    this.problemWriter = problemWriter;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String origin = request.getHeader(HttpHeaders.ORIGIN);
    if (origin != null
        && STATE_CHANGING_METHODS.contains(request.getMethod())
        && !allowedOrigins.contains(OriginNormalizer.normalize(origin))) {
      log.warn(
          "Rejected {} {} from disallowed origin {}",
          request.getMethod(),
          request.getRequestURI(),
          origin);
      problemWriter.write(request, response, ErrorCode.AUTH_ORIGIN_NOT_ALLOWED);
      return;
    }
    chain.doFilter(request, response);
  }
}
