package com.isidrosantiago.helpdesk.managers;

import com.isidrosantiago.helpdesk.constants.AppConstants;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.entities.User;
import com.isidrosantiago.helpdesk.events.UserDeactivatedEvent;
import com.isidrosantiago.helpdesk.exceptions.DomainException;
import com.isidrosantiago.helpdesk.exceptions.ErrorCode;
import com.isidrosantiago.helpdesk.repositories.UserAuthStatus;
import com.isidrosantiago.helpdesk.repositories.UserRepository;
import com.isidrosantiago.helpdesk.validation.Emails;
import java.util.Optional;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Business rules for user accounts: creation, credential checks, status changes and lookups. */
@Slf4j
@Component
public class UserManager {

  private final UserRepository userRepository;
  private final PasswordEncoder passwordEncoder;
  private final ApplicationEventPublisher events;

  /**
   * A real hash of a random password, compared against when the email is unknown so that a failed
   * login takes about as long whether or not the account exists.
   */
  private final String dummyHash;

  public UserManager(
      UserRepository userRepository,
      PasswordEncoder passwordEncoder,
      ApplicationEventPublisher events) {
    this.userRepository = userRepository;
    this.passwordEncoder = passwordEncoder;
    this.events = events;
    this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
  }

  /**
   * Deliberately not {@code @Transactional}: hashing takes about 100 ms and must not hold a
   * database connection. The existence check and the save each run in their own short repository
   * transaction, and the unique constraint settles a race between them.
   */
  public User create(String name, String email, String rawPassword, Role role) {
    if (role == Role.ADMIN) {
      throw new DomainException(ErrorCode.USER_ROLE_NOT_ALLOWED);
    }
    String normalized = Emails.normalize(email);
    if (userRepository.existsByEmail(normalized)) {
      throw new DomainException(ErrorCode.USER_EMAIL_TAKEN);
    }
    User user =
        User.builder()
            .name(name)
            .email(normalized)
            .passwordHash(passwordEncoder.encode(rawPassword))
            .role(role)
            .active(true)
            .build();
    try {
      User saved = userRepository.saveAndFlush(user);
      log.info("User created: id={}, role={}", saved.getId(), saved.getRole());
      return saved;
    } catch (DataIntegrityViolationException e) {
      if (!violatesEmailUniqueConstraint(e)) {
        throw e;
      }
      // Two concurrent requests passed the existence check; the unique constraint caught one.
      throw new DomainException(ErrorCode.USER_EMAIL_TAKEN);
    }
  }

  private static boolean violatesEmailUniqueConstraint(Throwable failure) {
    for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
      if (cause instanceof ConstraintViolationException violation
          && AppConstants.Constraints.USERS_EMAIL_UNIQUE.equalsIgnoreCase(
              violation.getConstraintName())) {
        return true;
      }
    }
    return false;
  }

  /**
   * Deliberately not {@code @Transactional}: the user is read in one short repository transaction
   * and the password is compared afterwards, so BCrypt never holds a database connection.
   */
  public User authenticate(String email, String rawPassword) {
    Optional<User> found = userRepository.findByEmail(Emails.normalize(email));
    if (found.isEmpty()) {
      passwordEncoder.matches(rawPassword, dummyHash);
      log.info("Login failed: unknown account");
      throw new DomainException(ErrorCode.AUTH_INVALID_CREDENTIALS);
    }
    User user = found.get();
    boolean passwordMatches = passwordEncoder.matches(rawPassword, user.getPasswordHash());
    if (!passwordMatches || !user.isActive()) {
      log.info("Login failed for user id={}", user.getId());
      throw new DomainException(ErrorCode.AUTH_INVALID_CREDENTIALS);
    }
    return user;
  }

  /**
   * Reads the target with a row lock, so a concurrent status change waits for this one to commit
   * and then sees its result: two simultaneous deactivations publish the event only once.
   */
  @Transactional
  public User updateStatus(Long actorId, Long targetId, boolean active) {
    User target =
        userRepository
            .findByIdForUpdate(targetId)
            .orElseThrow(() -> new DomainException(ErrorCode.USER_NOT_FOUND));
    if (!active && actorId.equals(targetId)) {
      throw new DomainException(ErrorCode.USER_SELF_DEACTIVATION);
    }
    if (target.isActive() == active) {
      return target;
    }
    target.setActive(active);
    User saved = userRepository.save(target);
    log.info("User status changed: actor={}, target={}, active={}", actorId, targetId, active);
    if (!active) {
      events.publishEvent(new UserDeactivatedEvent(targetId, saved.getRole(), actorId));
    }
    return saved;
  }

  @Transactional(readOnly = true)
  public User findById(Long id) {
    return userRepository
        .findById(id)
        .orElseThrow(() -> new DomainException(ErrorCode.USER_NOT_FOUND));
  }

  @Transactional(readOnly = true)
  public Page<User> findAll(Role role, Boolean active, Pageable pageable) {
    return userRepository.search(role, active, pageable);
  }

  @Transactional(readOnly = true)
  public Optional<UserAuthStatus> findAuthStatus(Long id) {
    return userRepository.findAuthStatusById(id);
  }
}
