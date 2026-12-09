package com.isidrosantiago.helpdesk.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.isidrosantiago.helpdesk.IntegrationTest;
import com.isidrosantiago.helpdesk.TestSettings;
import com.isidrosantiago.helpdesk.TestUsers;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.events.UserDeactivatedEvent;
import com.isidrosantiago.helpdesk.exceptions.DomainException;
import com.isidrosantiago.helpdesk.exceptions.ErrorCode;
import com.isidrosantiago.helpdesk.repositories.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.PayloadApplicationEvent;
import org.springframework.context.event.ApplicationEventMulticaster;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Two simultaneous deactivations of the same user must publish {@link UserDeactivatedEvent} only
 * once, or a listener (for example one that returns the agent's tickets to the queue) runs twice.
 *
 * <p>The interleaving is forced, not left to timing: the first deactivation stays uncommitted until
 * the second one has either finished or is waiting on a row lock in PostgreSQL.
 */
@IntegrationTest
class UserDeactivationConcurrencyIntegrationTest {

  private static final String TARGET = "concurrent-target@example.com";
  private static final String FIRST_ADMIN = "concurrent-admin-1@example.com";
  private static final String SECOND_ADMIN = "concurrent-admin-2@example.com";
  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  @Autowired private UserManager userManager;
  @Autowired private UserRepository userRepository;
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private ApplicationEventMulticaster multicaster;
  @Autowired private JdbcTemplate jdbcTemplate;

  private final AtomicInteger deactivationEvents = new AtomicInteger();
  private final ApplicationListener<ApplicationEvent> counter =
      event -> {
        if (event instanceof PayloadApplicationEvent<?> payload
            && payload.getPayload() instanceof UserDeactivatedEvent) {
          deactivationEvents.incrementAndGet();
        }
      };
  private final ExecutorService executor = Executors.newFixedThreadPool(2);

  @BeforeEach
  void listenForDeactivations() {
    multicaster.addApplicationListener(counter);
  }

  @AfterEach
  void cleanUp() {
    multicaster.removeApplicationListener(counter);
    executor.shutdownNow();
  }

  @Test
  void twoSimultaneousDeactivationsPublishTheEventOnce() throws Exception {
    Long adminId = userRepository.findByEmail(TestSettings.ADMIN_EMAIL).orElseThrow().getId();
    Long targetId =
        new TestUsers(userRepository, passwordEncoder).create(TARGET, Role.AGENT).getId();
    TransactionTemplate transaction = new TransactionTemplate(transactionManager);
    CountDownLatch firstHasDeactivated = new CountDownLatch(1);
    CountDownLatch releaseFirst = new CountDownLatch(1);

    Future<?> first =
        executor.submit(
            () ->
                transaction.executeWithoutResult(
                    status -> {
                      userManager.updateStatus(adminId, targetId, false);
                      firstHasDeactivated.countDown();
                      await(releaseFirst);
                    }));
    await(firstHasDeactivated);

    Future<?> second =
        executor.submit(
            () ->
                transaction.executeWithoutResult(
                    status -> userManager.updateStatus(adminId, targetId, false)));
    awaitFinishedOrBlockedOnALock(second);
    releaseFirst.countDown();

    first.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
    second.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
    assertThat(deactivationEvents).hasValue(1);
    assertThat(userRepository.findById(targetId).orElseThrow().isActive()).isFalse();
  }

  @Test
  void twoAdminsDeactivatingEachOtherAtOnceLeaveOneOfThemActive() throws Exception {
    TestUsers users = new TestUsers(userRepository, passwordEncoder);
    Long firstAdminId = users.create(FIRST_ADMIN, Role.ADMIN).getId();
    Long secondAdminId = users.create(SECOND_ADMIN, Role.ADMIN).getId();
    try {
      TransactionTemplate transaction = new TransactionTemplate(transactionManager);
      CountDownLatch firstHasDeactivated = new CountDownLatch(1);
      CountDownLatch releaseFirst = new CountDownLatch(1);

      Future<?> first =
          executor.submit(
              () ->
                  transaction.executeWithoutResult(
                      status -> {
                        userManager.updateStatus(firstAdminId, secondAdminId, false);
                        firstHasDeactivated.countDown();
                        await(releaseFirst);
                      }));
      await(firstHasDeactivated);

      Future<?> second =
          executor.submit(
              () ->
                  transaction.executeWithoutResult(
                      status -> userManager.updateStatus(secondAdminId, firstAdminId, false)));
      awaitFinishedOrBlockedOnALock(second);
      releaseFirst.countDown();

      first.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
      assertThatThrownBy(() -> second.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS))
          .isInstanceOf(ExecutionException.class)
          .cause()
          .isInstanceOfSatisfying(
              DomainException.class,
              e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AUTH_UNAUTHENTICATED));
      assertThat(userRepository.findById(firstAdminId).orElseThrow().isActive()).isTrue();
      assertThat(userRepository.findById(secondAdminId).orElseThrow().isActive()).isFalse();
    } finally {
      userRepository.deleteAllById(List.of(firstAdminId, secondAdminId));
    }
  }

  private static void await(CountDownLatch latch) {
    try {
      if (!latch.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
        throw new IllegalStateException("Timed out waiting for the other transaction");
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  /** Waits until the task has completed or its database session is waiting for a lock. */
  private void awaitFinishedOrBlockedOnALock(Future<?> task) {
    Instant deadline = Instant.now().plus(TIMEOUT);
    while (!task.isDone() && !aSessionIsWaitingForALock()) {
      if (Instant.now().isAfter(deadline)) {
        throw new IllegalStateException("The second deactivation neither finished nor blocked");
      }
      Thread.onSpinWait();
    }
  }

  private boolean aSessionIsWaitingForALock() {
    Integer waiting =
        jdbcTemplate.queryForObject(
            "select count(*) from pg_stat_activity"
                + " where datname = current_database() and wait_event_type = 'Lock'",
            Integer.class);
    return waiting != null && waiting > 0;
  }
}
