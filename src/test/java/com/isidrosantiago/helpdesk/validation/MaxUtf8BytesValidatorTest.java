package com.isidrosantiago.helpdesk.validation;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MaxUtf8BytesValidatorTest {

  private record Holder(@MaxUtf8Bytes(72) String value) {}

  private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

  private boolean valid(String value) {
    return validator.validate(new Holder(value)).isEmpty();
  }

  @Test
  void nullIsLeftToNotNull() {
    assertThat(valid(null)).isTrue();
  }

  @Test
  void asciiIsCountedOneBytePerCharacter() {
    assertThat(valid("a".repeat(72))).isTrue();
    assertThat(valid("a".repeat(73))).isFalse();
  }

  @Test
  void twoByteCharactersAreCountedByTheirBytes() {
    assertThat(valid("ñ".repeat(36))).isTrue();
    assertThat(valid("ñ".repeat(37))).isFalse();
  }

  @Test
  void characterOutsideTheBasicPlaneIsCountedAsFourBytes() {
    String emoji = new String(Character.toChars(0x1F600));
    assertThat(valid(emoji.repeat(18))).isTrue();
    assertThat(valid(emoji.repeat(19))).isFalse();
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "abc", "ñandú"})
  void shortValuesAreValid(String value) {
    assertThat(valid(value)).isTrue();
  }

  @Test
  void violationCarriesTheLimitForTheMessage() {
    var violations = validator.validate(new Holder("ñ".repeat(37)));

    assertThat(violations)
        .singleElement()
        .satisfies(
            v -> {
              assertThat(v.getPropertyPath().toString()).isEqualTo("value");
              assertThat(v.getConstraintDescriptor().getAttributes()).containsEntry("value", 72);
            });
  }
}
