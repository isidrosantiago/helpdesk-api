package com.isidrosantiago.helpdesk.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.isidrosantiago.helpdesk.config.AdminBootstrapProperties;
import com.isidrosantiago.helpdesk.constants.AppConstants;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.entities.User;
import com.isidrosantiago.helpdesk.repositories.UserRepository;
import jakarta.validation.Validation;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AdminBootstrapManagerTest {

  private static final String PASSWORD = "ChangeMe123";

  @Mock private UserRepository repository;
  @Mock private PasswordEncoder passwordEncoder;

  private final AdminBootstrapProperties properties = new AdminBootstrapProperties();
  private AdminBootstrapManager manager;
  private ListAppender<ILoggingEvent> logs;
  private Logger logger;

  @BeforeEach
  void setUp() {
    properties.setEmail(" Admin@Example.com ");
    properties.setPassword(PASSWORD);
    properties.setName("Root");
    manager =
        new AdminBootstrapManager(
            repository,
            passwordEncoder,
            properties,
            Validation.buildDefaultValidatorFactory().getValidator());
    logger = (Logger) LoggerFactory.getLogger(AdminBootstrapManager.class);
    logs = new ListAppender<>();
    logs.start();
    logger.addAppender(logs);
  }

  @AfterEach
  void tearDown() {
    logger.detachAppender(logs);
  }

  private void noAdminYet() {
    when(repository.existsByRole(Role.ADMIN)).thenReturn(false);
  }

  @Test
  void skipsWhenAnAdminAlreadyExistsEvenIfSettingsAreAbsent() {
    properties.setEmail(null);
    properties.setPassword(null);
    when(repository.existsByRole(Role.ADMIN)).thenReturn(true);

    manager.run();

    verify(repository, never()).save(any());
    verifyNoMoreInteractions(repository);
    verifyNoMoreInteractions(passwordEncoder);
  }

  @Test
  void createsAnActiveAdminWithAHashedPasswordWhenNoneExists() {
    noAdminYet();
    when(repository.findByEmail("admin@example.com")).thenReturn(Optional.empty());
    when(passwordEncoder.encode(PASSWORD)).thenReturn("hashed");
    when(repository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

    manager.run();

    ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
    verify(repository).save(saved.capture());
    User admin = saved.getValue();
    assertThat(admin.getEmail()).isEqualTo("admin@example.com");
    assertThat(admin.getName()).isEqualTo("Root");
    assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
    assertThat(admin.isActive()).isTrue();
    assertThat(admin.getPasswordHash()).isEqualTo("hashed");
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", "   "})
  void aBlankNameFallsBackToTheDefaultName(String blankName) {
    noAdminYet();
    properties.setName(blankName);
    when(repository.findByEmail("admin@example.com")).thenReturn(Optional.empty());
    when(passwordEncoder.encode(PASSWORD)).thenReturn("hashed");
    when(repository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

    manager.run();

    ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
    verify(repository).save(saved.capture());
    assertThat(saved.getValue().getName()).isEqualTo(AppConstants.Bootstrap.DEFAULT_ADMIN_NAME);
  }

  @Test
  void neverLogsThePassword() {
    noAdminYet();
    when(repository.findByEmail("admin@example.com")).thenReturn(Optional.empty());
    when(passwordEncoder.encode(PASSWORD)).thenReturn("hashed");
    when(repository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

    manager.run();

    assertThat(logs.list).isNotEmpty();
    assertThat(logs.list)
        .allSatisfy(e -> assertThat(e.getFormattedMessage()).doesNotContain(PASSWORD));
  }

  @Test
  void failsWhenThePasswordIsMissing() {
    noAdminYet();
    properties.setPassword("");

    assertThatThrownBy(manager::run)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ADMIN_PASSWORD")
        .hasMessageContaining("required");
    verify(repository, never()).save(any());
  }

  @Test
  void failsWhenTheEmailIsMissing() {
    noAdminYet();
    properties.setEmail(null);

    assertThatThrownBy(manager::run)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ADMIN_EMAIL")
        .hasMessageContaining("required");
  }

  @Test
  void failsWhenTheEmailIsInvalid() {
    noAdminYet();
    properties.setEmail("not-an-email");

    assertThatThrownBy(manager::run)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ADMIN_EMAIL")
        .hasMessageContaining("valid");
  }

  @Test
  void failsWhenTheEmailIsTooLongOnceLowerCased() {
    noAdminYet();
    // "İ" (U+0130) lower-cases to two chars, so this 200-char address becomes 260 chars.
    properties.setEmail(
        "İ".repeat(60) + "@" + "a".repeat(63) + "." + "b".repeat(63) + ".example.com");

    assertThatThrownBy(manager::run)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ADMIN_EMAIL")
        .hasMessageContaining("must not be longer than 254 characters")
        .hasMessageNotContaining("between 0");
    verify(repository, never()).save(any());
  }

  @Test
  void failsWhenThePasswordIsTooShortWithoutEchoingIt() {
    noAdminYet();
    properties.setPassword("short");

    assertThatThrownBy(manager::run)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ADMIN_PASSWORD")
        .hasMessageContaining("8")
        .hasMessageNotContaining("short");
  }

  @Test
  void failsWhenThePasswordIsTooLong() {
    noAdminYet();
    properties.setPassword("x".repeat(73));

    assertThatThrownBy(manager::run)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ADMIN_PASSWORD")
        .hasMessageContaining("72");
  }

  @Test
  void failsWhenTheNonAsciiPasswordExceedsTheByteLimitWithoutEchoingIt() {
    noAdminYet();
    String tooLong = "ñ".repeat(37);
    properties.setPassword(tooLong);

    assertThatThrownBy(manager::run)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ADMIN_PASSWORD")
        .hasMessageContaining("72 bytes")
        .hasMessageNotContaining(tooLong);
    verifyNoInteractions(passwordEncoder);
    verify(repository, never()).save(any());
  }

  @Test
  void acceptsANonAsciiPasswordOfExactlyTheByteLimit() {
    noAdminYet();
    String longest = "ñ".repeat(36);
    properties.setPassword(longest);
    when(repository.findByEmail("admin@example.com")).thenReturn(Optional.empty());
    when(passwordEncoder.encode(longest)).thenReturn("hashed");
    when(repository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

    manager.run();

    verify(repository).save(any(User.class));
  }

  @Test
  void failsWhenTheEmailBelongsToANonAdminUser() {
    noAdminYet();
    when(repository.findByEmail("admin@example.com"))
        .thenReturn(
            Optional.of(
                User.builder()
                    .id(5L)
                    .email("admin@example.com")
                    .role(Role.CLIENT)
                    .active(true)
                    .build()));

    assertThatThrownBy(manager::run)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ADMIN_EMAIL")
        .hasMessageContaining("already in use")
        .hasMessageNotContaining(PASSWORD);
    verify(repository, never()).save(any());
  }
}
