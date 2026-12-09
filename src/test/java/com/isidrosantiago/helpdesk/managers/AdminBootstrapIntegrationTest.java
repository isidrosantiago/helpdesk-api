package com.isidrosantiago.helpdesk.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.isidrosantiago.helpdesk.IntegrationTest;
import com.isidrosantiago.helpdesk.TestSettings;
import com.isidrosantiago.helpdesk.config.AdminBootstrapProperties;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.entities.User;
import com.isidrosantiago.helpdesk.repositories.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every test runs in a transaction that is rolled back, so nothing it deletes or creates reaches
 * the database shared with the other integration test classes, whatever the order they run in. Only
 * the bootstrap settings, which live in a singleton bean, are restored by hand.
 */
@IntegrationTest
@Transactional
class AdminBootstrapIntegrationTest {

  @Autowired private UserRepository userRepository;
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private AdminBootstrapManager bootstrapManager;
  @Autowired private AdminBootstrapProperties properties;

  @AfterEach
  void restoreSettings() {
    properties.setEmail(TestSettings.ADMIN_EMAIL);
    properties.setPassword(TestSettings.ADMIN_PASSWORD);
  }

  private void removeAllUsers() {
    userRepository.deleteAll();
    userRepository.flush();
  }

  private long adminCount() {
    return userRepository.findAll().stream().filter(u -> u.getRole() == Role.ADMIN).count();
  }

  // The context starts against a fresh container, so this row exists only because startup seeded
  // it.
  @Test
  void startupSeededTheAdminAgainstAnEmptyDatabase() {
    User admin = userRepository.findByEmail(TestSettings.ADMIN_EMAIL).orElseThrow();

    assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
    assertThat(admin.isActive()).isTrue();
    assertThat(admin.getName()).isEqualTo(TestSettings.ADMIN_NAME);
    assertThat(passwordEncoder.matches(TestSettings.ADMIN_PASSWORD, admin.getPasswordHash()))
        .isTrue();
    assertThat(adminCount()).isEqualTo(1);
  }

  @Test
  void bootstrapSeedsTheAdminWhenTheDatabaseIsEmpty() {
    removeAllUsers();

    bootstrapManager.run();

    User admin = userRepository.findByEmail(TestSettings.ADMIN_EMAIL).orElseThrow();
    assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
    assertThat(userRepository.count()).isEqualTo(1);
  }

  @Test
  void laterStartupsLeaveTheExistingAdminUntouched() {
    String hashBefore =
        userRepository.findByEmail(TestSettings.ADMIN_EMAIL).orElseThrow().getPasswordHash();
    properties.setPassword("SomethingElse123");

    bootstrapManager.run();

    assertThat(adminCount()).isEqualTo(1);
    assertThat(userRepository.findByEmail(TestSettings.ADMIN_EMAIL).orElseThrow().getPasswordHash())
        .isEqualTo(hashBefore);
  }

  @Test
  void startupFailsWhenNoAdminExistsAndThePasswordIsMissing() {
    removeAllUsers();
    properties.setPassword("");

    assertThatThrownBy(bootstrapManager::run)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ADMIN_PASSWORD")
        .hasMessageContaining("required");
    assertThat(userRepository.count()).isZero();
  }

  @Test
  void startupFailsNamingAdminPasswordWhenANonAsciiPasswordExceeds72Bytes() {
    removeAllUsers();
    String tooLong = "ñ".repeat(37);
    properties.setPassword(tooLong);

    assertThatThrownBy(bootstrapManager::run)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ADMIN_PASSWORD")
        .hasMessageContaining("72 bytes")
        .hasMessageNotContaining(tooLong)
        .hasMessageNotContaining("BCrypt");
    assertThat(userRepository.count()).isZero();
  }

  @Test
  void startupAcceptsANonAsciiPasswordOfExactly72Bytes() {
    removeAllUsers();
    String longest = "ñ".repeat(36);
    properties.setPassword(longest);

    bootstrapManager.run();

    User admin = userRepository.findByEmail(TestSettings.ADMIN_EMAIL).orElseThrow();
    assertThat(passwordEncoder.matches(longest, admin.getPasswordHash())).isTrue();
  }

  @Test
  void startupFailsWhenTheAdminEmailBelongsToAClient() {
    removeAllUsers();
    userRepository.save(
        User.builder()
            .name("Client")
            .email(TestSettings.ADMIN_EMAIL)
            .passwordHash("hash")
            .role(Role.CLIENT)
            .build());

    assertThatThrownBy(bootstrapManager::run)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ADMIN_EMAIL")
        .hasMessageContaining("already in use");
    assertThat(userRepository.findByEmail(TestSettings.ADMIN_EMAIL).orElseThrow().getRole())
        .isEqualTo(Role.CLIENT);
  }
}
