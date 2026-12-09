package com.isidrosantiago.helpdesk.validation;

import java.util.Locale;

/**
 * The one rule for normalizing email addresses, shared by user creation, login and the admin
 * bootstrap so that the stored value, the login lookup and the length check always agree.
 */
public final class Emails {

  private Emails() {}

  /**
   * Trims and lower-cases with {@link Locale#ROOT}. Lower-casing can lengthen the value (for
   * example "İ" becomes "i̇"), so length limits must be checked on the result. Returns {@code null}
   * for {@code null}.
   */
  public static String normalize(String email) {
    return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
  }
}
