package com.isidrosantiago.helpdesk.exceptions;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DomainExceptionTest {

  @Test
  void carriesTheErrorCodeAndArguments() {
    DomainException exception = new DomainException(ErrorCode.USER_NOT_FOUND, 42L);

    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.USER_NOT_FOUND);
    assertThat(exception.getArgs()).containsExactly(42L);
  }

  @Test
  void hasNoArgumentsByDefault() {
    assertThat(new DomainException(ErrorCode.USER_EMAIL_TAKEN).getArgs()).isEmpty();
  }

  @Test
  void clientSafeFlagComesFromTheCode() {
    assertThat(new DomainException(ErrorCode.USER_NOT_FOUND).isClientSafe()).isTrue();
    assertThat(new DomainException(ErrorCode.INTERNAL_ERROR).isClientSafe()).isFalse();
  }

  @Test
  void messageNamesTheCodeForLogs() {
    assertThat(new DomainException(ErrorCode.USER_NOT_FOUND).getMessage())
        .contains("USER_NOT_FOUND");
  }
}
