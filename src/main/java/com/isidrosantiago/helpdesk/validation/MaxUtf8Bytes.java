package com.isidrosantiago.helpdesk.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The text must take at most {@code value} bytes when encoded as UTF-8. Unlike {@code @Size}, which
 * counts characters, this matches limits that are expressed in bytes, such as BCrypt's 72-byte
 * input. {@code null} is valid; combine with {@code @NotNull} to reject it.
 */
@Documented
@Constraint(validatedBy = MaxUtf8BytesValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface MaxUtf8Bytes {

  int value();

  String message() default "{validation.maxBytes}";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};
}
