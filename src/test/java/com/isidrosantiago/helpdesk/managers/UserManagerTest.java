package com.isidrosantiago.helpdesk.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.entities.User;
import com.isidrosantiago.helpdesk.events.UserDeactivatedEvent;
import com.isidrosantiago.helpdesk.exceptions.DomainException;
import com.isidrosantiago.helpdesk.exceptions.ErrorCode;
import com.isidrosantiago.helpdesk.repositories.UserAuthStatus;
import com.isidrosantiago.helpdesk.repositories.UserRepository;
import java.sql.SQLException;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class UserManagerTest {

  private static final String DUMMY_HASH = "dummy-hash";

  @Mock private UserRepository repository;
  @Mock private PasswordEncoder passwordEncoder;
  @Mock private ApplicationEventPublisher events;

  private UserManager manager;

  @BeforeEach
  void setUp() {
    // The manager hashes one random password at construction to equalize login timing.
    when(passwordEncoder.encode(anyString())).thenReturn(DUMMY_HASH);
    manager = new UserManager(repository, passwordEncoder, events);
  }

  private static User user(Long id, String email, Role role, boolean active) {
    return User.builder()
        .id(id)
        .name("Name")
        .email(email)
        .passwordHash("stored-hash")
        .role(role)
        .active(active)
        .build();
  }

  private static User activeAdmin() {
    return user(1L, "admin@example.com", Role.ADMIN, true);
  }

  private void assertDomainError(Runnable action, ErrorCode code) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            DomainException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
  }

  // ---- 4.1 normalization and create ----

  @Test
  void createStoresNormalizedEmailHashedPasswordAndActiveUser() {
    when(repository.existsByEmail("ana@example.com")).thenReturn(false);
    when(passwordEncoder.encode("S3cretPass")).thenReturn("hashed");
    when(repository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

    User created = manager.create("Ana", " Ana@Example.com ", "S3cretPass", Role.AGENT);

    assertThat(created.getEmail()).isEqualTo("ana@example.com");
    assertThat(created.getName()).isEqualTo("Ana");
    assertThat(created.getPasswordHash()).isEqualTo("hashed");
    assertThat(created.getRole()).isEqualTo(Role.AGENT);
    assertThat(created.isActive()).isTrue();
  }

  @Test
  void createRejectsTheAdminRole() {
    assertDomainError(
        () -> manager.create("Eve", "eve@example.com", "S3cretPass", Role.ADMIN),
        ErrorCode.USER_ROLE_NOT_ALLOWED);

    verify(repository, never()).saveAndFlush(any());
  }

  @Test
  void createRejectsAnExistingEmailWhateverItsStatus() {
    when(repository.existsByEmail("ana@example.com")).thenReturn(true);

    assertDomainError(
        () -> manager.create("Ana", "ANA@example.com", "S3cretPass", Role.CLIENT),
        ErrorCode.USER_EMAIL_TAKEN);

    verify(repository, never()).saveAndFlush(any());
  }

  @Test
  void createTranslatesAUniqueConstraintRaceToEmailTaken() {
    when(repository.existsByEmail("ana@example.com")).thenReturn(false);
    when(passwordEncoder.encode("S3cretPass")).thenReturn("hashed");
    when(repository.saveAndFlush(any(User.class)))
        .thenThrow(integrityViolationOf("uk_users_email"));

    assertDomainError(
        () -> manager.create("Ana", "ana@example.com", "S3cretPass", Role.CLIENT),
        ErrorCode.USER_EMAIL_TAKEN);
  }

  @Test
  void theUniqueConstraintNameIsMatchedIgnoringCase() {
    when(repository.existsByEmail("ana@example.com")).thenReturn(false);
    when(passwordEncoder.encode("S3cretPass")).thenReturn("hashed");
    when(repository.saveAndFlush(any(User.class)))
        .thenThrow(integrityViolationOf("UK_USERS_EMAIL"));

    assertDomainError(
        () -> manager.create("Ana", "ana@example.com", "S3cretPass", Role.CLIENT),
        ErrorCode.USER_EMAIL_TAKEN);
  }

  @Test
  void createRethrowsAnyOtherIntegrityViolationUnchanged() {
    DataIntegrityViolationException otherConstraint = integrityViolationOf("users_name_check");
    DataIntegrityViolationException noConstraintDetails =
        new DataIntegrityViolationException("value too long for type character varying(100)");
    when(repository.existsByEmail("ana@example.com")).thenReturn(false);
    when(passwordEncoder.encode("S3cretPass")).thenReturn("hashed");
    when(repository.saveAndFlush(any(User.class)))
        .thenThrow(otherConstraint)
        .thenThrow(noConstraintDetails);

    assertThatThrownBy(() -> manager.create("Ana", "ana@example.com", "S3cretPass", Role.CLIENT))
        .isSameAs(otherConstraint);
    assertThatThrownBy(() -> manager.create("Ana", "ana@example.com", "S3cretPass", Role.CLIENT))
        .isSameAs(noConstraintDetails);
  }

  /** What Spring raises when the database rejects a row for the named constraint. */
  private static DataIntegrityViolationException integrityViolationOf(String constraintName) {
    return new DataIntegrityViolationException(
        "could not execute statement",
        new ConstraintViolationException(
            "could not execute statement", new SQLException("duplicate key"), constraintName));
  }

  // ---- 4.2 authenticate ----

  @Test
  void authenticateReturnsTheUserForValidCredentials() {
    User stored = user(1L, "agent@example.com", Role.AGENT, true);
    when(repository.findByEmail("agent@example.com")).thenReturn(Optional.of(stored));
    when(passwordEncoder.matches("S3cretPass", "stored-hash")).thenReturn(true);

    assertThat(manager.authenticate(" Agent@Example.COM ", "S3cretPass")).isSameAs(stored);
  }

  @Test
  void authenticateWithUnknownEmailStillComparesAgainstTheDummyHash() {
    when(repository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

    assertDomainError(
        () -> manager.authenticate("ghost@example.com", "whatever"),
        ErrorCode.AUTH_INVALID_CREDENTIALS);

    verify(passwordEncoder).matches("whatever", DUMMY_HASH);
  }

  @Test
  void authenticateRejectsAWrongPassword() {
    when(repository.findByEmail("agent@example.com"))
        .thenReturn(Optional.of(user(1L, "agent@example.com", Role.AGENT, true)));
    when(passwordEncoder.matches("wrong", "stored-hash")).thenReturn(false);

    assertDomainError(
        () -> manager.authenticate("agent@example.com", "wrong"),
        ErrorCode.AUTH_INVALID_CREDENTIALS);
  }

  @Test
  void authenticateRejectsAnInactiveUserEvenWithTheRightPassword() {
    when(repository.findByEmail("former@example.com"))
        .thenReturn(Optional.of(user(2L, "former@example.com", Role.CLIENT, false)));
    when(passwordEncoder.matches("S3cretPass", "stored-hash")).thenReturn(true);

    assertDomainError(
        () -> manager.authenticate("former@example.com", "S3cretPass"),
        ErrorCode.AUTH_INVALID_CREDENTIALS);
  }

  // ---- 4.3 updateStatus ----

  @Test
  void deactivatingAnActiveUserSavesAndPublishesAnEvent() {
    User target = user(7L, "agent@example.com", Role.AGENT, true);
    when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(activeAdmin()));
    when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(target));
    when(repository.save(target)).thenReturn(target);

    User result = manager.updateStatus(1L, 7L, false);

    assertThat(result.isActive()).isFalse();
    ArgumentCaptor<UserDeactivatedEvent> event =
        ArgumentCaptor.forClass(UserDeactivatedEvent.class);
    verify(events).publishEvent(event.capture());
    assertThat(event.getValue()).isEqualTo(new UserDeactivatedEvent(7L, Role.AGENT, 1L));
  }

  @Test
  void reactivatingSavesWithoutAnEvent() {
    User target = user(7L, "client@example.com", Role.CLIENT, false);
    when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(target));
    when(repository.save(target)).thenReturn(target);

    User result = manager.updateStatus(1L, 7L, true);

    assertThat(result.isActive()).isTrue();
    verify(events, never()).publishEvent(any(Object.class));
  }

  @Test
  void repeatingTheCurrentStatusIsANoOp() {
    User target = user(7L, "agent@example.com", Role.AGENT, false);
    when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(activeAdmin()));
    when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(target));

    User result = manager.updateStatus(1L, 7L, false);

    assertThat(result).isSameAs(target);
    verify(repository, never()).save(any());
    verifyNoInteractions(events);
  }

  @Test
  void updateStatusOfUnknownUserIsNotFound() {
    when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(activeAdmin()));
    when(repository.findByIdForUpdate(99L)).thenReturn(Optional.empty());

    assertDomainError(() -> manager.updateStatus(1L, 99L, false), ErrorCode.USER_NOT_FOUND);
  }

  @Test
  void updateStatusReadsTheUserWithARowLockAndNotThePlainLookup() {
    User target = user(7L, "agent@example.com", Role.AGENT, true);
    when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(activeAdmin()));
    when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(target));
    when(repository.save(target)).thenReturn(target);

    manager.updateStatus(1L, 7L, false);

    verify(repository, never()).findById(any());
  }

  @Test
  void aDeactivationByAnAdminWhoIsNoLongerActiveIsRejected() {
    User target = user(7L, "admin2@example.com", Role.ADMIN, true);
    when(repository.findByIdForUpdate(1L))
        .thenReturn(Optional.of(user(1L, "admin@example.com", Role.ADMIN, false)));
    when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(target));

    assertDomainError(() -> manager.updateStatus(1L, 7L, false), ErrorCode.AUTH_UNAUTHENTICATED);

    assertThat(target.isActive()).isTrue();
    verify(repository, never()).save(any());
    verifyNoInteractions(events);
  }

  @Test
  void aDeactivationLocksTheActorAndTheTargetInIdOrder() {
    User target = user(7L, "agent@example.com", Role.AGENT, true);
    when(repository.findByIdForUpdate(9L))
        .thenReturn(Optional.of(user(9L, "admin2@example.com", Role.ADMIN, true)));
    when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(target));
    when(repository.save(target)).thenReturn(target);

    manager.updateStatus(9L, 7L, false);

    InOrder order = inOrder(repository);
    order.verify(repository).findByIdForUpdate(7L);
    order.verify(repository).findByIdForUpdate(9L);
  }

  @Test
  void anAdminCannotDeactivateThemselves() {
    User self = user(1L, "admin@example.com", Role.ADMIN, true);
    when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(self));

    assertDomainError(() -> manager.updateStatus(1L, 1L, false), ErrorCode.USER_SELF_DEACTIVATION);

    assertThat(self.isActive()).isTrue();
    verify(repository, never()).save(any());
    verifyNoInteractions(events);
  }

  // ---- 4.4 lookups ----

  @Test
  void findByIdReturnsTheUserOrNotFound() {
    User found = user(3L, "a@example.com", Role.CLIENT, true);
    when(repository.findById(3L)).thenReturn(Optional.of(found));
    when(repository.findById(4L)).thenReturn(Optional.empty());

    assertThat(manager.findById(3L)).isSameAs(found);
    assertDomainError(() -> manager.findById(4L), ErrorCode.USER_NOT_FOUND);
  }

  @Test
  void findAllDelegatesFiltersAndPageableToTheRepository() {
    Pageable pageable = PageRequest.of(0, 20);
    Page<User> page =
        new PageImpl<>(java.util.List.of(user(1L, "a@example.com", Role.AGENT, true)));
    when(repository.search(Role.AGENT, true, pageable)).thenReturn(page);

    assertThat(manager.findAll(Role.AGENT, true, pageable)).isSameAs(page);
  }

  @Test
  void findAuthStatusReadsTheProjectionById() {
    UserAuthStatus status = new UserAuthStatus(5L, "a@example.com", Role.CLIENT, true);
    when(repository.findAuthStatusById(5L)).thenReturn(Optional.of(status));
    when(repository.findAuthStatusById(6L)).thenReturn(Optional.empty());

    assertThat(manager.findAuthStatus(5L)).contains(status);
    assertThat(manager.findAuthStatus(6L)).isEmpty();
    verify(repository, never()).findById(eq(5L));
  }
}
