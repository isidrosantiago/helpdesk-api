package com.isidrosantiago.helpdesk.security;

import com.isidrosantiago.helpdesk.exceptions.ErrorCode;
import com.isidrosantiago.helpdesk.exceptions.ProblemDetailFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.stereotype.Component;

/**
 * Writes the shared error body from code that runs outside Spring MVC (security filters, entry
 * points), where the exception handler cannot help.
 */
@Component
public class ProblemResponseWriter {

  private final ProblemDetailFactory problems;
  private final JacksonJsonHttpMessageConverter converter = new JacksonJsonHttpMessageConverter();

  public ProblemResponseWriter(ProblemDetailFactory problems) {
    this.problems = problems;
  }

  public void write(HttpServletRequest request, HttpServletResponse response, ErrorCode code)
      throws IOException {
    ProblemDetail problem = problems.create(code, request);
    response.setStatus(problem.getStatus());
    converter.write(
        problem, MediaType.APPLICATION_PROBLEM_JSON, new ServletServerHttpResponse(response));
  }
}
