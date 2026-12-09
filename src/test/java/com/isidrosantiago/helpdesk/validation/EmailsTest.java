package com.isidrosantiago.helpdesk.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import org.junit.jupiter.api.Test;

class EmailsTest {

  @Test
  void normalizesByTrimmingAndLowerCasing() {
    assertThat(Emails.normalize("  Ana@Example.COM ")).isEqualTo("ana@example.com");
  }

  @Test
  void lowerCasesWithTheRootLocaleNotTheDefaultOne() {
    Locale original = Locale.getDefault();
    try {
      // Under a Turkish locale "I" would become a dotless "ı".
      Locale.setDefault(Locale.forLanguageTag("tr"));
      assertThat(Emails.normalize("INFO@EXAMPLE.COM")).isEqualTo("info@example.com");
    } finally {
      Locale.setDefault(original);
    }
  }

  @Test
  void lowerCasingCanMakeTheAddressLonger() {
    assertThat(Emails.normalize("İ@example.com")).isEqualTo("i̇@example.com").hasSize(14);
  }

  @Test
  void keepsNullAsNull() {
    assertThat(Emails.normalize(null)).isNull();
  }
}
