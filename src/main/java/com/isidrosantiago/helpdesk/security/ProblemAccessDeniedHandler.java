package com.isidrosantiago.helpdesk.security;

import com.isidrosantiago.helpdesk.exceptions.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/** Answers a forbidden request raised inside the filter chain with 403 AUTH_FORBIDDEN. */
@Component
@RequiredArgsConstructor
public class ProblemAccessDeniedHandler implements AccessDeniedHandler {

  private final ProblemResponseWriter problemWriter;

  @Override
  public void handle(
      HttpServletRequest request,
      HttpServletResponse response,
      AccessDeniedException accessDeniedException)
      throws IOException {
    problemWriter.write(request, response, ErrorCode.AUTH_FORBIDDEN);
  }
}
