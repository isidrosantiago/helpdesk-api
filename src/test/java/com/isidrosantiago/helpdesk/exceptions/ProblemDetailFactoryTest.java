package com.isidrosantiago.helpdesk.exceptions;

import static org.assertj.core.api.Assertions.assertThat;

import com.isidrosantiago.helpdesk.config.LocaleConfig;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.ProblemDetail;
import org.springframework.mock.web.MockHttpServletRequest;

class ProblemDetailFactoryTest {

  private static final Instant NOW = Instant.parse("2026-01-02T03:04:05Z");

  private final ProblemDetailFactory factory =
      new ProblemDetailFactory(messageSource(), localeResolver(), Clock.fixed(NOW, ZoneOffset.UTC));

  private static ResourceBundleMessageSource messageSource() {
    ResourceBundleMessageSource source = new ResourceBundleMessageSource();
    source.setBasename("messages");
    source.setDefaultEncoding("UTF-8");
    source.setFallbackToSystemLocale(false);
    return source;
  }

  private static org.springframework.web.servlet.LocaleResolver localeResolver() {
    return new LocaleConfig().localeResolver();
  }

  private static MockHttpServletRequest request(String path, String acceptLanguage) {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
    if (acceptLanguage != null) {
      request.addHeader("Accept-Language", acceptLanguage);
    }
    return request;
  }

  @Test
  void buildsAnEnglishProblemWithStandardAndExtensionFields() {
    ProblemDetail problem = factory.create(ErrorCode.USER_NOT_FOUND, request("/users/9", null));

    assertThat(problem.getStatus()).isEqualTo(404);
    assertThat(problem.getTitle()).isEqualTo("Not Found");
    assertThat(problem.getDetail()).isEqualTo("User not found.");
    assertThat(problem.getInstance()).hasToString("/users/9");
    assertThat(problem.getProperties())
        .containsEntry("code", "USER_NOT_FOUND")
        .containsEntry("message", "User not found.")
        .containsEntry("timestamp", NOW)
        .doesNotContainKey("errors");
  }

  @Test
  void localizesDetailAndMessageToSpanishWhenPreferred() {
    ProblemDetail problem = factory.create(ErrorCode.USER_NOT_FOUND, request("/users/9", "es"));

    assertThat(problem.getDetail()).isEqualTo("Usuario no encontrado.");
    assertThat(problem.getProperties()).containsEntry("message", "Usuario no encontrado.");
  }

  @Test
  void includesFieldErrorsForValidationFailures() {
    ProblemDetail problem =
        factory.createValidation(
            request("/users", null),
            List.of(new ValidationError("email", "must be a valid email address")));

    assertThat(problem.getStatus()).isEqualTo(400);
    assertThat(problem.getProperties()).containsEntry("code", "VALIDATION_FAILED");
    assertThat(problem.getProperties().get("errors"))
        .isEqualTo(List.of(new ValidationError("email", "must be a valid email address")));
  }

  @Test
  void usesTheGenericMessageAndDropsArgumentsWhenTheCodeIsNotClientSafe() {
    ProblemDetail problem =
        factory.create(ErrorCode.INTERNAL_ERROR, request("/users", null), "select * from users");

    assertThat(problem.getStatus()).isEqualTo(500);
    assertThat(problem.getDetail())
        .isEqualTo("An unexpected error occurred. Please try again later.");
    assertThat(problem.getDetail()).doesNotContain("select");
    assertThat(problem.getProperties()).containsEntry("code", "INTERNAL_ERROR");
  }

  @Test
  void ignoresAnUnusableRequestUriInsteadOfFailing() {
    ProblemDetail problem = factory.create(ErrorCode.AUTH_UNAUTHENTICATED, request("/a b", null));

    assertThat(problem.getStatus()).isEqualTo(401);
    assertThat(problem.getInstance()).isNull();
  }

  @Test
  void errorsPropertyIsAbsentUnlessProvided() {
    Map<String, Object> properties =
        factory.create(ErrorCode.AUTH_FORBIDDEN, request("/users", null)).getProperties();

    assertThat(properties).doesNotContainKey("errors");
  }
}
