package com.isidrosantiago.helpdesk.constants;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.Sort;

/** Central place for constants shared across layers. */
public final class AppConstants {

  private AppConstants() {}

  /** JWT settings and claim names. */
  public static final class Jwt {
    public static final String DEFAULT_ISSUER = "helpdesk-api";
    public static final String CLAIM_ROLE = "role";
    public static final int MIN_SECRET_BYTES = 32;
    public static final Duration MIN_EXPIRATION = Duration.ofSeconds(1);
    public static final String TOKEN_TYPE = "Bearer";

    /** No tolerance: a token is rejected as soon as its expiration time has passed. */
    public static final Duration CLOCK_SKEW = Duration.ZERO;

    private Jwt() {}
  }

  /** Auth cookie settings. */
  public static final class Cookie {
    public static final String NAME = "helpdesk_token";
    public static final String PATH = "/";
    public static final String SAME_SITE = "Lax";

    private Cookie() {}
  }

  /** Pagination limits for list endpoints. */
  public static final class Pagination {
    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 20;
    public static final int MIN_SIZE = 1;
    public static final int MAX_SIZE = 100;
    public static final Sort USER_LIST_SORT =
        Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private Pagination() {}
  }

  /** Field length limits shared by validation and the schema. */
  public static final class Fields {
    public static final int NAME_MAX = 100;
    public static final int EMAIL_MAX = 254;
    public static final int PASSWORD_MIN = 8;

    /**
     * BCrypt ignores or rejects input beyond 72 bytes, so the limit is in bytes, not characters.
     */
    public static final int PASSWORD_MAX_BYTES = 72;

    public static final int PASSWORD_HASH_MAX = 100;
    public static final int ROLE_MAX = 20;

    private Fields() {}
  }

  /** Internationalization settings. */
  public static final class I18n {
    public static final Locale DEFAULT_LOCALE = Locale.ENGLISH;
    public static final List<Locale> SUPPORTED_LOCALES =
        List.of(Locale.ENGLISH, Locale.forLanguageTag("es"));
    public static final String ERROR_KEY_PREFIX = "error.";

    private I18n() {}
  }

  /** Names of database constraints that the code reacts to. */
  public static final class Constraints {
    public static final String USERS_EMAIL_UNIQUE = "uk_users_email";

    private Constraints() {}
  }

  /** Defaults for the bootstrap administrator. */
  public static final class Bootstrap {
    public static final String DEFAULT_ADMIN_NAME = "Administrator";

    private Bootstrap() {}
  }
}
