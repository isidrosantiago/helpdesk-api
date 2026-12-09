package com.isidrosantiago.helpdesk.exceptions;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ErrorCodeTest {

  private static final Map<ErrorCode, HttpStatus> EXPECTED_STATUS =
      Map.ofEntries(
          Map.entry(ErrorCode.AUTH_INVALID_CREDENTIALS, HttpStatus.UNAUTHORIZED),
          Map.entry(ErrorCode.AUTH_UNAUTHENTICATED, HttpStatus.UNAUTHORIZED),
          Map.entry(ErrorCode.AUTH_FORBIDDEN, HttpStatus.FORBIDDEN),
          Map.entry(ErrorCode.AUTH_ORIGIN_NOT_ALLOWED, HttpStatus.FORBIDDEN),
          Map.entry(ErrorCode.VALIDATION_FAILED, HttpStatus.BAD_REQUEST),
          Map.entry(ErrorCode.MALFORMED_REQUEST, HttpStatus.BAD_REQUEST),
          Map.entry(ErrorCode.USER_ROLE_NOT_ALLOWED, HttpStatus.BAD_REQUEST),
          Map.entry(ErrorCode.USER_NOT_FOUND, HttpStatus.NOT_FOUND),
          Map.entry(ErrorCode.USER_EMAIL_TAKEN, HttpStatus.CONFLICT),
          Map.entry(ErrorCode.USER_SELF_DEACTIVATION, HttpStatus.CONFLICT),
          Map.entry(ErrorCode.RESOURCE_NOT_FOUND, HttpStatus.NOT_FOUND),
          Map.entry(ErrorCode.METHOD_NOT_ALLOWED, HttpStatus.METHOD_NOT_ALLOWED),
          Map.entry(ErrorCode.UNSUPPORTED_MEDIA_TYPE, HttpStatus.UNSUPPORTED_MEDIA_TYPE),
          Map.entry(ErrorCode.REQUEST_REJECTED, HttpStatus.BAD_REQUEST),
          Map.entry(ErrorCode.INTERNAL_ERROR, HttpStatus.INTERNAL_SERVER_ERROR));

  @Test
  void everyCodeHasTheDocumentedStatus() {
    assertThat(EXPECTED_STATUS).hasSize(ErrorCode.values().length);
    for (ErrorCode code : ErrorCode.values()) {
      assertThat(code.getStatus()).as(code.name()).isEqualTo(EXPECTED_STATUS.get(code));
    }
  }

  @Test
  void messageKeyIsErrorPrefixPlusCodeName() {
    for (ErrorCode code : ErrorCode.values()) {
      assertThat(code.getMessageKey()).isEqualTo("error." + code.name());
    }
  }

  @Test
  void onlyInternalErrorIsNotClientSafe() {
    for (ErrorCode code : ErrorCode.values()) {
      assertThat(code.isClientSafe()).as(code.name()).isEqualTo(code != ErrorCode.INTERNAL_ERROR);
    }
  }

  @Test
  void everyCodeHasAMessageInEnglishAndSpanish() throws Exception {
    for (String file : new String[] {"messages_en.properties", "messages_es.properties"}) {
      Properties bundle = new Properties();
      try (var in = getClass().getClassLoader().getResourceAsStream(file)) {
        bundle.load(new InputStreamReader(in, StandardCharsets.UTF_8));
      }
      for (ErrorCode code : ErrorCode.values()) {
        assertThat(bundle.getProperty(code.getMessageKey())).as(code.name()).isNotBlank();
      }
    }
  }
}
