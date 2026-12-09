package com.isidrosantiago.helpdesk.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.isidrosantiago.helpdesk.config.AuthCookieProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;

class AuthCookieFactoryTest {

  private static AuthCookieFactory factory(boolean secure, String domain) {
    AuthCookieProperties properties = new AuthCookieProperties();
    properties.setSecure(secure);
    properties.setDomain(domain);
    return new AuthCookieFactory(properties);
  }

  @Test
  void secureByDefaultWithNoDomain() {
    assertThat(new AuthCookieProperties().isSecure()).isTrue();
    assertThat(new AuthCookieProperties().getDomain()).isNull();
  }

  @Test
  void loginCookieCarriesTheTokenWithTheRequiredAttributes() {
    ResponseCookie cookie = factory(true, null).create("the-token", 3600);

    assertThat(cookie.getName()).isEqualTo("helpdesk_token");
    assertThat(cookie.getValue()).isEqualTo("the-token");
    assertThat(cookie.isHttpOnly()).isTrue();
    assertThat(cookie.isSecure()).isTrue();
    assertThat(cookie.getSameSite()).isEqualTo("Lax");
    assertThat(cookie.getPath()).isEqualTo("/");
    assertThat(cookie.getMaxAge()).isEqualTo(Duration.ofSeconds(3600));
    assertThat(cookie.getDomain()).isNull();
  }

  @Test
  void secureAttributeIsOmittedWhenDisabled() {
    ResponseCookie cookie = factory(false, null).create("the-token", 3600);

    assertThat(cookie.isSecure()).isFalse();
    assertThat(cookie.isHttpOnly()).isTrue();
    assertThat(cookie.getSameSite()).isEqualTo("Lax");
    assertThat(cookie.toString()).doesNotContain("Secure");
  }

  @Test
  void domainIsSetOnlyWhenConfigured() {
    assertThat(factory(true, "example.com").create("t", 60).getDomain()).isEqualTo("example.com");
    assertThat(factory(true, "").create("t", 60).getDomain()).isNull();
    assertThat(factory(true, "  ").create("t", 60).getDomain()).isNull();
  }

  @Test
  void expiringCookieIsEmptyWithZeroMaxAgeAndTheSameAttributes() {
    ResponseCookie cookie = factory(true, "example.com").expire();

    assertThat(cookie.getName()).isEqualTo("helpdesk_token");
    assertThat(cookie.getValue()).isEmpty();
    assertThat(cookie.getMaxAge()).isEqualTo(Duration.ZERO);
    assertThat(cookie.isHttpOnly()).isTrue();
    assertThat(cookie.isSecure()).isTrue();
    assertThat(cookie.getSameSite()).isEqualTo("Lax");
    assertThat(cookie.getPath()).isEqualTo("/");
    assertThat(cookie.getDomain()).isEqualTo("example.com");
    assertThat(cookie.toString()).contains("Max-Age=0");
  }

  @Test
  void expiringCookieWithoutSecureOrDomainMirrorsTheLoginCookie() {
    ResponseCookie cookie = factory(false, null).expire();

    assertThat(cookie.isSecure()).isFalse();
    assertThat(cookie.getDomain()).isNull();
  }
}
