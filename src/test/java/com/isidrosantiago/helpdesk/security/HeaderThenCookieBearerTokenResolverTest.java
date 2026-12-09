package com.isidrosantiago.helpdesk.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

class HeaderThenCookieBearerTokenResolverTest {

  private final HeaderThenCookieBearerTokenResolver resolver =
      new HeaderThenCookieBearerTokenResolver();

  private static MockHttpServletRequest request() {
    return new MockHttpServletRequest("GET", "/users/me");
  }

  @Test
  void usesTheHeaderWhenOnlyTheHeaderIsPresent() {
    MockHttpServletRequest request = request();
    request.addHeader("Authorization", "Bearer header-token");

    assertThat(resolver.resolve(request)).isEqualTo("header-token");
  }

  @Test
  void usesTheCookieWhenOnlyTheCookieIsPresent() {
    MockHttpServletRequest request = request();
    request.setCookies(new Cookie("helpdesk_token", "cookie-token"));

    assertThat(resolver.resolve(request)).isEqualTo("cookie-token");
  }

  @Test
  void headerWinsWhenBothArePresent() {
    MockHttpServletRequest request = request();
    request.addHeader("Authorization", "Bearer header-token");
    request.setCookies(new Cookie("helpdesk_token", "cookie-token"));

    assertThat(resolver.resolve(request)).isEqualTo("header-token");
  }

  @Test
  void malformedBearerHeaderFailsWithoutFallingBackToTheCookie() {
    MockHttpServletRequest request = request();
    request.addHeader("Authorization", "Bearer not a valid token!");
    request.setCookies(new Cookie("helpdesk_token", "cookie-token"));

    assertThatThrownBy(() -> resolver.resolve(request))
        .isInstanceOf(InvalidBearerTokenException.class);
  }

  @Test
  void nonBearerHeaderDoesNotFallBackToTheCookie() {
    MockHttpServletRequest request = request();
    request.addHeader("Authorization", "Basic dXNlcjpwYXNz");
    request.setCookies(new Cookie("helpdesk_token", "cookie-token"));

    assertThat(resolver.resolve(request)).isNull();
  }

  @Test
  void returnsNullWhenThereIsNoTokenAtAll() {
    assertThat(resolver.resolve(request())).isNull();
  }

  @Test
  void ignoresOtherCookiesAndEmptyTokenCookie() {
    MockHttpServletRequest request = request();
    request.setCookies(new Cookie("other", "x"), new Cookie("helpdesk_token", ""));

    assertThat(resolver.resolve(request)).isNull();
  }
}
