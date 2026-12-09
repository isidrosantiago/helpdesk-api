package com.isidrosantiago.helpdesk.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.servlet.LocaleResolver;

class LocaleConfigTest {

  private final LocaleResolver resolver = new LocaleConfig().localeResolver();

  private Locale resolve(String acceptLanguage) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    if (acceptLanguage != null) {
      request.addHeader("Accept-Language", acceptLanguage);
    }
    return resolver.resolveLocale(request);
  }

  @Test
  void spanishIsSelectedWhenPreferred() {
    assertThat(resolve("es")).isEqualTo(Locale.forLanguageTag("es"));
    assertThat(resolve("es-MX,es;q=0.9,en;q=0.5").getLanguage()).isEqualTo("es");
  }

  @Test
  void englishIsSelectedWhenPreferred() {
    assertThat(resolve("en-US,en;q=0.9").getLanguage()).isEqualTo("en");
  }

  @Test
  void unsupportedOrMissingLanguageDefaultsToEnglish() {
    assertThat(resolve("fr")).isEqualTo(Locale.ENGLISH);
    assertThat(resolve(null)).isEqualTo(Locale.ENGLISH);
  }
}
