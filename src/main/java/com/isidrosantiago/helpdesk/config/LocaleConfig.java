package com.isidrosantiago.helpdesk.config;

import com.isidrosantiago.helpdesk.constants.AppConstants;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.i18n.AcceptHeaderLocaleResolver;

/** Picks the response language from the Accept-Language header (en or es, default en). */
@Configuration(proxyBeanMethods = false)
public class LocaleConfig {

  @Bean
  public LocaleResolver localeResolver() {
    AcceptHeaderLocaleResolver resolver = new AcceptHeaderLocaleResolver();
    resolver.setSupportedLocales(AppConstants.I18n.SUPPORTED_LOCALES);
    resolver.setDefaultLocale(AppConstants.I18n.DEFAULT_LOCALE);
    return resolver;
  }
}
