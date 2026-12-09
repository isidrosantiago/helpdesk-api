package com.isidrosantiago.helpdesk.exceptions;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.LocaleResolver;

/**
 * Builds the one error body used everywhere: by the exception handler and by the security filters,
 * so a client sees the same shape whichever layer rejects the request.
 */
@Component
@RequiredArgsConstructor
public class ProblemDetailFactory {

  private final MessageSource messageSource;
  private final LocaleResolver localeResolver;
  private final Clock clock;

  public ProblemDetail create(ErrorCode code, HttpServletRequest request, Object... args) {
    Locale locale = localeResolver.resolveLocale(request);
    // A code that is not client-safe never exposes its own text or arguments.
    ErrorCode shown = code.isClientSafe() ? code : ErrorCode.INTERNAL_ERROR;
    Object[] shownArgs = code.isClientSafe() ? args : new Object[0];
    String message = messageSource.getMessage(shown.getMessageKey(), shownArgs, locale);

    ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.getStatus(), message);
    problem.setTitle(code.getStatus().getReasonPhrase());
    problem.setInstance(instance(request));
    problem.setProperty("code", code.name());
    problem.setProperty("message", message);
    problem.setProperty("timestamp", clock.instant());
    return problem;
  }

  /**
   * A client error whose status is decided by Spring rather than by an {@link ErrorCode}: the body
   * carries the generic {@link ErrorCode#REQUEST_REJECTED} code and message, never the exception's
   * own text.
   */
  public ProblemDetail createRejected(HttpStatusCode status, HttpServletRequest request) {
    ProblemDetail problem = create(ErrorCode.REQUEST_REJECTED, request);
    problem.setStatus(status.value());
    HttpStatus known = HttpStatus.resolve(status.value());
    problem.setTitle(known != null ? known.getReasonPhrase() : null);
    return problem;
  }

  public ProblemDetail createValidation(HttpServletRequest request, List<ValidationError> errors) {
    ProblemDetail problem = create(ErrorCode.VALIDATION_FAILED, request);
    problem.setProperty("errors", errors);
    return problem;
  }

  private static URI instance(HttpServletRequest request) {
    try {
      return URI.create(request.getRequestURI());
    } catch (IllegalArgumentException e) {
      return null;
    }
  }
}
