package com.isidrosantiago.helpdesk;

/** Test-only configuration values. Never use these outside tests. */
public final class TestSettings {

  public static final String JWT_SECRET = "test-only-jwt-secret-that-is-at-least-32-bytes-long";
  public static final String ADMIN_EMAIL = "admin@example.com";
  public static final String ADMIN_PASSWORD = "AdminPass123";
  public static final String ADMIN_NAME = "Test Admin";
  public static final String ALLOWED_ORIGIN = "https://app.example.com";
  public static final String DISALLOWED_ORIGIN = "https://evil.example.net";

  private TestSettings() {}
}
