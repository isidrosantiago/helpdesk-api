package com.isidrosantiago.helpdesk.security;

import org.springframework.security.core.AuthenticationException;

/**
 * The token could not be checked because a system failed (for example the database), not because
 * the token is bad. It extends {@link AuthenticationException} so the bearer-token filter hands it
 * to the entry point, which answers 500 instead of 401. A subclass of {@code
 * AuthenticationServiceException} would not do: the filter rethrows that one to the servlet
 * container, whose error dispatch is answered with 401 because {@code /error} requires
 * authentication.
 */
public class AuthenticationUnavailableException extends AuthenticationException {

  public AuthenticationUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
