package com.isidrosantiago.helpdesk;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.AliasFor;
import org.springframework.test.context.TestPropertySource;

/** A {@code @WebMvcTest} slice wired with the application's real security and error handling. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@WebMvcTest
@Import(WebSliceTestConfig.class)
@TestPropertySource(
    properties = {
      "helpdesk.security.jwt.secret=" + TestSettings.JWT_SECRET,
      "helpdesk.security.cors.allowed-origins=" + TestSettings.ALLOWED_ORIGIN
    })
public @interface ControllerTest {

  /** The controllers under test. */
  @AliasFor(annotation = WebMvcTest.class, attribute = "controllers")
  Class<?>[] value() default {};
}
