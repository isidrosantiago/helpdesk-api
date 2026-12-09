package com.isidrosantiago.helpdesk.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class PasswordConfigTest {

  private final PasswordEncoder encoder = new PasswordConfig().passwordEncoder();

  @Test
  void usesBcrypt() {
    assertThat(encoder).isInstanceOf(BCryptPasswordEncoder.class);
  }

  @Test
  void hashDiffersFromTheRawPasswordAndMatches() {
    String hash = encoder.encode("S3cretPass");

    assertThat(hash).isNotEqualTo("S3cretPass").startsWith("$2");
    assertThat(encoder.matches("S3cretPass", hash)).isTrue();
    assertThat(encoder.matches("wrong-pass", hash)).isFalse();
  }

  @Test
  void hashesAreSalted() {
    assertThat(encoder.encode("S3cretPass")).isNotEqualTo(encoder.encode("S3cretPass"));
  }
}
