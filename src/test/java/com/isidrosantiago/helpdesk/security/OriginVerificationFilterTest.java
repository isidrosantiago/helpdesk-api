package com.isidrosantiago.helpdesk.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.isidrosantiago.helpdesk.config.ClockConfig;
import com.isidrosantiago.helpdesk.config.CorsProperties;
import com.isidrosantiago.helpdesk.config.LocaleConfig;
import com.isidrosantiago.helpdesk.exceptions.ProblemDetailFactory;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.cors.CorsConfiguration;

class OriginVerificationFilterTest {

  private static final String ALLOWED = "https://app.example.com";
  private static final String EVIL = "https://evil.example.net";

  private final OriginVerificationFilter filter = filter(List.of(ALLOWED));

  static OriginVerificationFilter filter(List<String> allowedOrigins) {
    CorsProperties properties = new CorsProperties();
    properties.setAllowedOrigins(allowedOrigins);
    ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
    messages.setBasename("messages");
    messages.setDefaultEncoding("UTF-8");
    messages.setFallbackToSystemLocale(false);
    ProblemDetailFactory factory =
        new ProblemDetailFactory(
            messages, new LocaleConfig().localeResolver(), new ClockConfig().clock());
    return new OriginVerificationFilter(properties, new ProblemResponseWriter(factory));
  }

  private record Result(MockHttpServletResponse response, MockFilterChain chain) {
    boolean chainCalled() {
      return chain.getRequest() != null;
    }
  }

  private Result run(OriginVerificationFilter filter, String method, String origin, String lang)
      throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest(method, "/users/7");
    if (origin != null) {
      request.addHeader("Origin", origin);
    }
    if (lang != null) {
      request.addHeader("Accept-Language", lang);
    }
    MockHttpServletResponse response = new MockHttpServletResponse();
    MockFilterChain chain = new MockFilterChain();
    filter.doFilter(request, response, chain);
    return new Result(response, chain);
  }

  @ParameterizedTest
  @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
  void stateChangingRequestFromADisallowedOriginIsRejectedWithoutCallingTheChain(String method)
      throws Exception {
    Result result = run(filter, method, EVIL, null);

    assertThat(result.chainCalled()).isFalse();
    assertThat(result.response().getStatus()).isEqualTo(403);
    assertThat(result.response().getContentType()).startsWith("application/problem+json");
    assertThat(result.response().getContentAsString())
        .contains("\"code\":\"AUTH_ORIGIN_NOT_ALLOWED\"")
        .contains("\"status\":403")
        .contains("The origin of this request is not allowed.");
  }

  @Test
  void rejectionIsLocalizedToSpanish() throws Exception {
    Result result = run(filter, "POST", EVIL, "es");

    assertThat(result.response().getContentAsString())
        .contains("El origen de esta solicitud no está permitido.");
  }

  @ParameterizedTest
  @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
  void allowedOriginPassesThrough(String method) throws Exception {
    Result result = run(filter, method, ALLOWED, null);

    assertThat(result.chainCalled()).isTrue();
    assertThat(result.response().getStatus()).isEqualTo(200);
  }

  @ParameterizedTest
  @ValueSource(strings = {"POST", "PATCH", "DELETE"})
  void missingOriginPassesThrough(String method) throws Exception {
    assertThat(run(filter, method, null, null).chainCalled()).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"GET", "HEAD", "OPTIONS"})
  void safeMethodsPassThroughEvenFromADisallowedOrigin(String method) throws Exception {
    assertThat(run(filter, method, EVIL, null).chainCalled()).isTrue();
  }

  @Test
  void anEmptyAllowListRejectsEveryBrowserWrite() throws Exception {
    Result result = run(filter(List.of()), "POST", ALLOWED, null);

    assertThat(result.chainCalled()).isFalse();
    assertThat(result.response().getStatus()).isEqualTo(403);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "https://app.example.com/",
        "https://APP.Example.com",
        "HTTPS://App.Example.COM/",
        "  https://app.example.com  "
      })
  void configuredAndIncomingOriginsAreComparedLikeCors(String spelling) throws Exception {
    assertThat(run(filter(List.of(spelling)), "POST", ALLOWED, null).chainCalled()).isTrue();
    assertThat(run(filter(List.of(ALLOWED)), "POST", spelling.trim(), null).chainCalled()).isTrue();
  }

  @Test
  void aBlankConfiguredEntryAllowsNothing() throws Exception {
    assertThat(run(filter(List.of(" ", "")), "POST", "", null).chainCalled()).isFalse();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "https://app.example.com",
        "https://app.example.com/",
        "https://APP.example.com",
        "https://other.example.com",
        "http://app.example.com",
        "https://app.example.com:8443"
      })
  void theFilterAndTheCorsConfigurationAgreeOnEveryOrigin(String incoming) throws Exception {
    List<String> configured = List.of("https://App.Example.com/");
    CorsProperties properties = new CorsProperties();
    properties.setAllowedOrigins(configured);
    CorsConfiguration cors =
        new SecurityConfig()
            .corsConfigurationSource(properties)
            .getCorsConfiguration(new MockHttpServletRequest("POST", "/users"));

    boolean corsAllows = cors.checkOrigin(incoming) != null;
    boolean filterAllows = run(filter(configured), "POST", incoming, null).chainCalled();

    assertThat(filterAllows).isEqualTo(corsAllows);
  }

  @Test
  void originMatchingIsExact() throws Exception {
    assertThat(run(filter, "POST", ALLOWED + ".evil.net", null).chainCalled()).isFalse();
    assertThat(run(filter, "POST", "http://app.example.com", null).chainCalled()).isFalse();
    assertThat(run(filter, "POST", "null", null).chainCalled()).isFalse();
  }
}
