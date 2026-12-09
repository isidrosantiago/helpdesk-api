package com.isidrosantiago.helpdesk;

import com.isidrosantiago.helpdesk.config.ClockConfig;
import com.isidrosantiago.helpdesk.config.JwtConfig;
import com.isidrosantiago.helpdesk.config.LocaleConfig;
import com.isidrosantiago.helpdesk.config.PropertiesConfig;
import com.isidrosantiago.helpdesk.exceptions.GlobalExceptionHandler;
import com.isidrosantiago.helpdesk.exceptions.ProblemDetailFactory;
import com.isidrosantiago.helpdesk.security.AuthCookieFactory;
import com.isidrosantiago.helpdesk.security.ProblemAccessDeniedHandler;
import com.isidrosantiago.helpdesk.security.ProblemAuthenticationEntryPoint;
import com.isidrosantiago.helpdesk.security.ProblemResponseWriter;
import com.isidrosantiago.helpdesk.security.SecurityConfig;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

/**
 * The shared pieces a controller slice needs to behave like the real application: security rules,
 * error handling, i18n and the cookie factory. Tests supply a {@code UserManager} mock.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import({
  SecurityConfig.class,
  PropertiesConfig.class,
  JwtConfig.class,
  ClockConfig.class,
  LocaleConfig.class,
  GlobalExceptionHandler.class,
  ProblemDetailFactory.class,
  ProblemResponseWriter.class,
  ProblemAuthenticationEntryPoint.class,
  ProblemAccessDeniedHandler.class,
  AuthCookieFactory.class
})
public class WebSliceTestConfig {}
