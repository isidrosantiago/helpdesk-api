package com.isidrosantiago.helpdesk.exceptions;

import com.isidrosantiago.helpdesk.constants.AppConstants;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/** Stable API error codes, each with its HTTP status and message bundle key. */
@Getter
public enum ErrorCode {
  AUTH_INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, true),
  AUTH_UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, true),
  AUTH_FORBIDDEN(HttpStatus.FORBIDDEN, true),
  AUTH_ORIGIN_NOT_ALLOWED(HttpStatus.FORBIDDEN, true),
  VALIDATION_FAILED(HttpStatus.BAD_REQUEST, true),
  MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, true),
  USER_ROLE_NOT_ALLOWED(HttpStatus.BAD_REQUEST, true),
  USER_NOT_FOUND(HttpStatus.NOT_FOUND, true),
  USER_EMAIL_TAKEN(HttpStatus.CONFLICT, true),
  USER_SELF_DEACTIVATION(HttpStatus.CONFLICT, true),
  RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, true),
  METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, true),
  UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, true),
  /**
   * Any other client error Spring classifies itself; the actual status comes from the exception.
   */
  REQUEST_REJECTED(HttpStatus.BAD_REQUEST, true),
  INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, false);

  private final HttpStatus status;
  private final String messageKey;

  /** Whether the localized message may be shown to clients as is. */
  private final boolean clientSafe;

  ErrorCode(HttpStatus status, boolean clientSafe) {
    this.status = status;
    this.messageKey = AppConstants.I18n.ERROR_KEY_PREFIX + name();
    this.clientSafe = clientSafe;
  }
}
