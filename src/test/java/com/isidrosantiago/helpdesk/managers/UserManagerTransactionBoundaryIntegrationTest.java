package com.isidrosantiago.helpdesk.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.isidrosantiago.helpdesk.IntegrationTest;
import com.isidrosantiago.helpdesk.TestUsers;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.repositories.UserRepository;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * BCrypt takes about 100 ms, so it must never run while a database transaction (and therefore a
 * pooled connection) is open, or a burst of logins would exhaust the pool.
 */
@IntegrationTest
class UserManagerTransactionBoundaryIntegrationTest {

  private static final String EMAIL = "boundary-agent@example.com";

  @Autowired private UserManager userManager;
  @Autowired private UserRepository userRepository;
  @MockitoSpyBean private PasswordEncoder passwordEncoder;

  /** One entry per encoder call: whether a transaction was active at that moment. */
  private final List<Boolean> transactionActiveDuringHashing = new ArrayList<>();

  @BeforeEach
  void recordTransactionStateOnEveryHashing() {
    transactionActiveDuringHashing.clear();
    doAnswer(
            invocation -> {
              transactionActiveDuringHashing.add(
                  TransactionSynchronizationManager.isActualTransactionActive());
              return invocation.callRealMethod();
            })
        .when(passwordEncoder)
        .matches(any(), any());
    doAnswer(
            invocation -> {
              transactionActiveDuringHashing.add(
                  TransactionSynchronizationManager.isActualTransactionActive());
              return invocation.callRealMethod();
            })
        .when(passwordEncoder)
        .encode(any());
  }

  @Test
  void authenticatingAKnownUserComparesThePasswordOutsideATransaction() {
    new TestUsers(userRepository, passwordEncoder).create(EMAIL, Role.AGENT);
    transactionActiveDuringHashing.clear();

    userManager.authenticate(EMAIL, TestUsers.PASSWORD);

    assertThat(transactionActiveDuringHashing).containsExactly(false);
  }

  @Test
  void authenticatingAnUnknownEmailComparesTheDummyHashOutsideATransaction() {
    try {
      userManager.authenticate("nobody-boundary@example.com", "whatever");
    } catch (RuntimeException expected) {
      // The 401 is covered elsewhere; only the timing-equalizing comparison matters here.
    }

    assertThat(transactionActiveDuringHashing).containsExactly(false);
  }

  @Test
  void creatingAUserHashesThePasswordOutsideATransaction() {
    userRepository.findByEmail("boundary-new@example.com").ifPresent(userRepository::delete);

    userManager.create("New", "boundary-new@example.com", TestUsers.PASSWORD, Role.CLIENT);

    assertThat(transactionActiveDuringHashing).containsExactly(false);
  }
}
