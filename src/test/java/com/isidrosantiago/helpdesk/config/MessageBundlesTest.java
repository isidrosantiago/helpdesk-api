package com.isidrosantiago.helpdesk.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.context.MessageSourceAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.context.MessageSource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

@SpringJUnitConfig(
    classes = MessageSourceAutoConfiguration.class,
    initializers = ConfigDataApplicationContextInitializer.class)
class MessageBundlesTest {

  private static final Locale ES = Locale.forLanguageTag("es");

  private static final List<String> REQUIRED_KEYS =
      List.of(
          "error.AUTH_INVALID_CREDENTIALS",
          "error.AUTH_UNAUTHENTICATED",
          "error.AUTH_FORBIDDEN",
          "error.AUTH_ORIGIN_NOT_ALLOWED",
          "error.VALIDATION_FAILED",
          "error.MALFORMED_REQUEST",
          "error.USER_ROLE_NOT_ALLOWED",
          "error.USER_NOT_FOUND",
          "error.USER_EMAIL_TAKEN",
          "error.USER_SELF_DEACTIVATION",
          "error.RESOURCE_NOT_FOUND",
          "error.METHOD_NOT_ALLOWED",
          "error.UNSUPPORTED_MEDIA_TYPE",
          "error.REQUEST_REJECTED",
          "error.INTERNAL_ERROR",
          "validation.required",
          "validation.email",
          "validation.size",
          "validation.minLength",
          "validation.maxBytes",
          "validation.invalid");

  @Autowired private MessageSource messageSource;

  private static Properties load(String file) throws Exception {
    Properties properties = new Properties();
    try (InputStream in = MessageBundlesTest.class.getClassLoader().getResourceAsStream(file)) {
      assertThat(in).as("bundle %s exists", file).isNotNull();
      properties.load(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
    }
    return properties;
  }

  @Test
  void englishAndSpanishBundlesDefineTheSameKeys() throws Exception {
    Set<String> en = new TreeSet<>(load("messages_en.properties").stringPropertyNames());
    Set<String> es = new TreeSet<>(load("messages_es.properties").stringPropertyNames());
    Set<String> defaults = new TreeSet<>(load("messages.properties").stringPropertyNames());

    assertThat(es).isEqualTo(en);
    assertThat(defaults).isEqualTo(en);
  }

  @Test
  void bundlesContainEveryRequiredKeyWithANonBlankValue() throws Exception {
    for (String file : List.of("messages_en.properties", "messages_es.properties")) {
      Properties bundle = load(file);
      for (String key : REQUIRED_KEYS) {
        assertThat(bundle.getProperty(key)).as("%s in %s", key, file).isNotBlank();
      }
    }
  }

  @Test
  void spanishTextDiffersFromEnglishForEveryRequiredKey() {
    for (String key : REQUIRED_KEYS) {
      String en = messageSource.getMessage(key, null, Locale.ENGLISH);
      String es = messageSource.getMessage(key, null, ES);
      assertThat(es).as(key).isNotEqualTo(en);
    }
  }

  @Test
  void unsupportedLanguageFallsBackToEnglishNotToTheSystemLocale() {
    String french = messageSource.getMessage("error.USER_NOT_FOUND", null, Locale.FRENCH);

    assertThat(french)
        .isEqualTo(messageSource.getMessage("error.USER_NOT_FOUND", null, Locale.ENGLISH));
  }
}
