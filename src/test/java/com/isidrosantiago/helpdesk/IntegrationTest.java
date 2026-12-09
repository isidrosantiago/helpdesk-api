package com.isidrosantiago.helpdesk;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * Full-context integration test against a Testcontainers PostgreSQL, with test-only values for the
 * settings the application requires. Tests that share these exact settings reuse one context.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@SpringBootTest(
    properties = {
      "helpdesk.security.jwt.secret=" + TestSettings.JWT_SECRET,
      "helpdesk.bootstrap.admin.email=" + TestSettings.ADMIN_EMAIL,
      "helpdesk.bootstrap.admin.password=" + TestSettings.ADMIN_PASSWORD,
      "helpdesk.bootstrap.admin.name=" + TestSettings.ADMIN_NAME,
      "helpdesk.security.cors.allowed-origins=" + TestSettings.ALLOWED_ORIGIN
    })
public @interface IntegrationTest {}
