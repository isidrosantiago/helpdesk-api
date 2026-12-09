package com.isidrosantiago.helpdesk.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the application's configuration properties. Kept out of the main class so that Spring
 * Boot test slices do not bind (and validate) settings they do not need.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({
  AdminBootstrapProperties.class,
  JwtProperties.class,
  AuthCookieProperties.class,
  CorsProperties.class
})
public class PropertiesConfig {}
