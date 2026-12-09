package com.isidrosantiago.helpdesk.security;

import com.isidrosantiago.helpdesk.exceptions.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * Answers every unauthenticated or invalid-token request with 401 AUTH_UNAUTHENTICATED, except when
 * the token could not be checked because of a system failure: that is a 500 INTERNAL_ERROR, so a
 * client does not think its valid token was rejected.
 */
@Component
@RequiredArgsConstructor
public class ProblemAuthenticationEntryPoint implements AuthenticationEntryPoint {

  private final ProblemResponseWriter problemWriter;

  @Override
  public void commence(
      HttpServletRequest request,
      HttpServletResponse response,
      AuthenticationException authException)
      throws IOException {
    if (authException instanceof AuthenticationUnavailableException) {
      problemWriter.write(request, response, ErrorCode.INTERNAL_ERROR);
      return;
    }
    response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
    problemWriter.write(request, response, ErrorCode.AUTH_UNAUTHENTICATED);
  }
}
