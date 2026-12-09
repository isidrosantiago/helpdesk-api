package com.isidrosantiago.helpdesk.managers;

import com.isidrosantiago.helpdesk.config.AdminBootstrapProperties;
import com.isidrosantiago.helpdesk.constants.AppConstants;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.entities.User;
import com.isidrosantiago.helpdesk.repositories.UserRepository;
import com.isidrosantiago.helpdesk.validation.Emails;
import com.isidrosantiago.helpdesk.validation.MaxUtf8Bytes;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Creates the first administrator at startup when no administrator exists yet. */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrapManager {

  private final UserRepository userRepository;
  private final PasswordEncoder passwordEncoder;
  private final AdminBootstrapProperties properties;
  private final Validator validator;

  /** The settings checked with the same rules as {@code POST /users}. */
  private record Settings(
      @NotBlank @Email @Size(max = AppConstants.Fields.EMAIL_MAX) String email,
      @NotBlank
          @Size(min = AppConstants.Fields.PASSWORD_MIN)
          @MaxUtf8Bytes(AppConstants.Fields.PASSWORD_MAX_BYTES)
          String password,
      @NotBlank @Size(max = AppConstants.Fields.NAME_MAX) String name) {}

  @Transactional
  public void run() {
    if (userRepository.existsByRole(Role.ADMIN)) {
      log.info("Admin bootstrap skipped: an administrator already exists");
      return;
    }
    // Normalized before validation, as POST /users does, so the length limit applies to the stored
    // value.
    Settings settings =
        new Settings(
            Emails.normalize(properties.getEmail()),
            properties.getPassword(),
            nameOrDefault(properties.getName()));
    validate(settings);

    String email = settings.email();
    if (userRepository.findByEmail(email).isPresent()) {
      throw new IllegalStateException(
          "ADMIN_EMAIL is already in use by a non-admin user; use a different email or remove that"
              + " user");
    }
    User admin =
        userRepository.save(
            User.builder()
                .name(settings.name())
                .email(email)
                .passwordHash(passwordEncoder.encode(settings.password()))
                .role(Role.ADMIN)
                .active(true)
                .build());
    log.info("Bootstrap administrator created: id={}", admin.getId());
  }

  /** Whether an administrator exists now, in a transaction of its own. */
  public boolean adminExists() {
    return userRepository.existsByRole(Role.ADMIN);
  }

  // An empty ADMIN_NAME in .env binds "", which Spring's ${ADMIN_NAME:default} does not replace.
  private static String nameOrDefault(String name) {
    return name == null || name.isBlank() ? AppConstants.Bootstrap.DEFAULT_ADMIN_NAME : name;
  }

  private void validate(Settings settings) {
    List<String> problems =
        validator.validate(settings).stream()
            .sorted(Comparator.comparing(v -> v.getPropertyPath().toString()))
            .map(AdminBootstrapManager::describe)
            .toList();
    if (!problems.isEmpty()) {
      throw new IllegalStateException(
          "Cannot create the bootstrap administrator: " + String.join("; ", problems));
    }
  }

  private static String describeSize(String setting, java.util.Map<String, Object> attributes) {
    int min = (int) attributes.get("min");
    int max = (int) attributes.get("max");
    if (max == Integer.MAX_VALUE) {
      return setting + " must have at least " + min + " characters";
    }
    if (min == 0) {
      return setting + " must not be longer than " + max + " characters";
    }
    return setting + " must be between " + min + " and " + max + " characters";
  }

  // Describes the problem without echoing the offending value, so a password is never exposed.
  private static String describe(ConstraintViolation<Settings> violation) {
    String field = violation.getPropertyPath().toString();
    String setting = "ADMIN_" + field.toUpperCase(java.util.Locale.ROOT);
    return switch (violation
        .getConstraintDescriptor()
        .getAnnotation()
        .annotationType()
        .getSimpleName()) {
      case "NotBlank" -> setting + " is required when no administrator exists";
      case "Email" -> setting + " must be a valid email address";
      case "MaxUtf8Bytes" ->
          setting
              + " must not be longer than "
              + violation.getConstraintDescriptor().getAttributes().get("value")
              + " bytes (UTF-8)";
      default -> describeSize(setting, violation.getConstraintDescriptor().getAttributes());
    };
  }
}
