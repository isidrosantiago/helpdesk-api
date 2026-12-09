package com.isidrosantiago.helpdesk.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;

import com.isidrosantiago.helpdesk.IntegrationTest;
import com.isidrosantiago.helpdesk.constants.AppConstants;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.exceptions.DomainException;
import com.isidrosantiago.helpdesk.exceptions.ErrorCode;
import com.isidrosantiago.helpdesk.repositories.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** Which database integrity violations are reported as "email taken", against real PostgreSQL. */
@IntegrationTest
class UserManagerIntegrityIntegrationTest {

  private static final String EMAIL = "integrity@example.com";

  @Autowired private UserManager userManager;
  @MockitoSpyBean private UserRepository userRepository;

  @AfterEach
  void cleanUp() {
    userRepository.findByEmail(EMAIL).ifPresent(userRepository::delete);
  }

  @Test
  void theUniqueConstraintOnEmailIsReportedAsEmailTaken() {
    userManager.create("First", EMAIL, "S3cretPass", Role.CLIENT);
    // Two concurrent requests both pass the existence check; only the constraint stops the second.
    doReturn(false).when(userRepository).existsByEmail(anyString());

    assertThatThrownBy(() -> userManager.create("Second", EMAIL, "S3cretPass", Role.CLIENT))
        .isInstanceOfSatisfying(
            DomainException.class,
            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.USER_EMAIL_TAKEN));
  }

  @Test
  void anyOtherIntegrityViolationIsNotReportedAsEmailTaken() {
    String tooLong = "n".repeat(AppConstants.Fields.NAME_MAX + 1);

    assertThatThrownBy(() -> userManager.create(tooLong, EMAIL, "S3cretPass", Role.CLIENT))
        .isInstanceOf(DataIntegrityViolationException.class);
  }
}
