package com.isidrosantiago.helpdesk.exceptions;

import lombok.Getter;

/** A business rule violation, translated to an error response by {@link GlobalExceptionHandler}. */
@Getter
public class DomainException extends RuntimeException {

  private final ErrorCode errorCode;
  private final transient Object[] args;

  public DomainException(ErrorCode errorCode, Object... args) {
    super(errorCode.name());
    this.errorCode = errorCode;
    this.args = args;
  }

  public boolean isClientSafe() {
    return errorCode.isClientSafe();
  }
}
