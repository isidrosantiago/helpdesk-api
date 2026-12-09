package com.isidrosantiago.helpdesk.exceptions;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.databind.exc.InvalidFormatException;

/** The single place where exceptions raised by controllers become error responses. */
@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class GlobalExceptionHandler {

  private final ProblemDetailFactory problems;
  private final MessageSource messageSource;
  private final LocaleResolver localeResolver;

  @ExceptionHandler(DomainException.class)
  public ResponseEntity<ProblemDetail> handleDomain(
      DomainException exception, HttpServletRequest request) {
    if (exception.isClientSafe()) {
      log.info("Request rejected with {}", exception.getErrorCode());
    } else {
      log.error(
          "Domain failure that is not safe to expose: {}", exception.getErrorCode(), exception);
    }
    return respond(problems.create(exception.getErrorCode(), request, exception.getArgs()));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ProblemDetail> handleValidation(
      MethodArgumentNotValidException exception, HttpServletRequest request) {
    Locale locale = localeResolver.resolveLocale(request);
    List<ValidationError> errors =
        exception.getBindingResult().getFieldErrors().stream()
            .map(
                error ->
                    new ValidationError(error.getField(), messageSource.getMessage(error, locale)))
            .sorted(Comparator.comparing(ValidationError::field))
            .toList();
    log.info(
        "Request rejected: invalid fields {}",
        errors.stream().map(ValidationError::field).toList());
    return respond(problems.createValidation(request, errors));
  }

  /**
   * An unknown enum value (for example an unknown role) is an invalid field, so it is reported as a
   * validation failure naming the field. Any other unreadable body is a malformed request.
   */
  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<ProblemDetail> handleUnreadable(
      HttpMessageNotReadableException exception, HttpServletRequest request) {
    if (exception.getCause() instanceof InvalidFormatException invalid
        && invalid.getTargetType() != null
        && invalid.getTargetType().isEnum()
        && !invalid.getPath().isEmpty()) {
      String field = invalid.getPath().get(invalid.getPath().size() - 1).getPropertyName();
      if (field != null) {
        String message =
            messageSource.getMessage(
                "validation.invalid", null, localeResolver.resolveLocale(request));
        log.info("Request rejected: invalid value for field {}", field);
        return respond(
            problems.createValidation(request, List.of(new ValidationError(field, message))));
      }
    }
    return handleMalformed(exception, request);
  }

  @ExceptionHandler({
    MethodArgumentTypeMismatchException.class,
    MissingServletRequestParameterException.class
  })
  public ResponseEntity<ProblemDetail> handleMalformed(
      Exception exception, HttpServletRequest request) {
    log.info("Malformed request: {}", exception.getClass().getSimpleName());
    return respond(problems.create(ErrorCode.MALFORMED_REQUEST, request));
  }

  @ExceptionHandler(AccessDeniedException.class)
  public ResponseEntity<ProblemDetail> handleAccessDenied(HttpServletRequest request) {
    log.info("Access denied for {} {}", request.getMethod(), request.getRequestURI());
    return respond(problems.create(ErrorCode.AUTH_FORBIDDEN, request));
  }

  @ExceptionHandler(NoResourceFoundException.class)
  public ResponseEntity<ProblemDetail> handleNoResource(HttpServletRequest request) {
    return respond(problems.create(ErrorCode.RESOURCE_NOT_FOUND, request));
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  public ResponseEntity<ProblemDetail> handleMethodNotSupported(
      HttpRequestMethodNotSupportedException exception, HttpServletRequest request) {
    HttpHeaders headers = new HttpHeaders();
    if (exception.getSupportedHttpMethods() != null) {
      headers.setAllow(exception.getSupportedHttpMethods());
    }
    return respond(problems.create(ErrorCode.METHOD_NOT_ALLOWED, request), headers);
  }

  @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
  public ResponseEntity<ProblemDetail> handleMediaTypeNotSupported(HttpServletRequest request) {
    return respond(problems.create(ErrorCode.UNSUPPORTED_MEDIA_TYPE, request));
  }

  /**
   * Spring's own exceptions that carry an HTTP status ({@link ErrorResponse}) and are not handled
   * above, for example a 406 for an unsupported {@code Accept} header. A 4xx keeps its status with
   * the generic {@code REQUEST_REJECTED} body and is logged below ERROR, because it is the client's
   * mistake. Anything else is an unexpected failure.
   */
  @ExceptionHandler(Exception.class)
  public ResponseEntity<ProblemDetail> handleUnexpected(
      Exception exception, HttpServletRequest request) {
    if (exception instanceof ErrorResponse errorResponse
        && errorResponse.getStatusCode().is4xxClientError()) {
      log.info(
          "Request rejected with {}: {}",
          errorResponse.getStatusCode().value(),
          exception.getClass().getSimpleName());
      return respond(
          problems.createRejected(errorResponse.getStatusCode(), request),
          errorResponse.getHeaders());
    }
    log.error(
        "Unexpected error handling {} {}", request.getMethod(), request.getRequestURI(), exception);
    return respond(problems.create(ErrorCode.INTERNAL_ERROR, request));
  }

  private static ResponseEntity<ProblemDetail> respond(ProblemDetail problem) {
    return respond(problem, new HttpHeaders());
  }

  private static ResponseEntity<ProblemDetail> respond(ProblemDetail problem, HttpHeaders headers) {
    return ResponseEntity.status(problem.getStatus())
        .headers(headers)
        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
        .body(problem);
  }
}
