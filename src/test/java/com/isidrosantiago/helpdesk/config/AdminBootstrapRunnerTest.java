package com.isidrosantiago.helpdesk.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.isidrosantiago.helpdesk.managers.AdminBootstrapManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class AdminBootstrapRunnerTest {

  @Mock private AdminBootstrapManager manager;
  @InjectMocks private AdminBootstrapRunner runner;

  @Test
  void runsTheBootstrap() {
    runner.run(new DefaultApplicationArguments());

    verify(manager).run();
  }

  @Test
  void startsWhenAnotherInstanceCreatedTheAdministratorFirst() {
    doThrow(new DataIntegrityViolationException("duplicate email")).when(manager).run();
    when(manager.adminExists()).thenReturn(true);

    assertThatCode(() -> runner.run(new DefaultApplicationArguments())).doesNotThrowAnyException();
  }

  @Test
  void failsWhenTheConstraintViolationLeftNoAdministrator() {
    doThrow(new DataIntegrityViolationException("duplicate email")).when(manager).run();
    when(manager.adminExists()).thenReturn(false);

    assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
        .isInstanceOf(DataIntegrityViolationException.class);
  }
}
