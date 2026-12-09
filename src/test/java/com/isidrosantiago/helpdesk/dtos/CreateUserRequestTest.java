package com.isidrosantiago.helpdesk.dtos;

import static org.assertj.core.api.Assertions.assertThat;

import com.isidrosantiago.helpdesk.entities.Role;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.Test;

class CreateUserRequestTest {

  private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

  private static CreateUserRequest request(String email) {
    return new CreateUserRequest("Ana", email, "S3cretPass", Role.AGENT);
  }

  @Test
  void theEmailIsTrimmedBeforeItIsValidated() {
    CreateUserRequest request = request("  ana@example.com \t");

    assertThat(request.email()).isEqualTo("ana@example.com");
    assertThat(validator.validate(request)).isEmpty();
  }

  @Test
  void theEmailIsLowerCasedBeforeItIsValidated() {
    assertThat(request(" Ana@Example.COM ").email()).isEqualTo("ana@example.com");
  }

  @Test
  void theLengthLimitAppliesToTheLowerCasedEmail() {
    // "İ" (U+0130) lower-cases to two chars, so this 240-char address becomes 280 chars. It
    // is a valid address before and after lower-casing, so only the length limit can reject it.
    String email =
        "a".repeat(64)
            + "@"
            + "İ".repeat(20)
            + "."
            + "İ".repeat(20)
            + "."
            + "b".repeat(60)
            + "."
            + "c".repeat(60)
            + ".example.com";
    assertThat(email).hasSize(240);

    CreateUserRequest request = request(email);

    assertThat(request.email()).hasSize(280);
    assertThat(validator.validate(request))
        .singleElement()
        .satisfies(
            violation -> {
              assertThat(violation.getPropertyPath()).hasToString("email");
              assertThat(violation.getConstraintDescriptor().getAnnotation())
                  .isInstanceOf(Size.class);
            });
  }

  @Test
  void aWhitespaceOnlyEmailIsStillBlank() {
    assertThat(validator.validate(request("   ")))
        .extracting(violation -> violation.getPropertyPath().toString())
        .containsExactly("email");
  }

  @Test
  void aMissingEmailStaysMissing() {
    assertThat(request(null).email()).isNull();
    assertThat(validator.validate(request(null))).hasSize(1);
  }

  @Test
  void anInvalidEmailIsStillRejected() {
    assertThat(validator.validate(request(" not-an-email ")))
        .extracting(violation -> violation.getPropertyPath().toString())
        .containsExactly("email");
  }
}
