package com.isidrosantiago.helpdesk.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.isidrosantiago.helpdesk.dtos.LoginRequest;
import com.isidrosantiago.helpdesk.dtos.TokenResponse;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.entities.User;
import com.isidrosantiago.helpdesk.exceptions.DomainException;
import com.isidrosantiago.helpdesk.exceptions.ErrorCode;
import com.isidrosantiago.helpdesk.managers.IssuedToken;
import com.isidrosantiago.helpdesk.managers.TokenManager;
import com.isidrosantiago.helpdesk.managers.UserManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

  @Mock private UserManager userManager;
  @Mock private TokenManager tokenManager;
  @InjectMocks private AuthService authService;

  @Test
  void loginAuthenticatesIssuesATokenAndMapsItToTheResponse() {
    User user =
        User.builder().id(5L).email("agent@example.com").role(Role.AGENT).active(true).build();
    when(userManager.authenticate("agent@example.com", "S3cretPass")).thenReturn(user);
    when(tokenManager.issue(user)).thenReturn(new IssuedToken("jwt-value", 1800));

    TokenResponse response = authService.login(new LoginRequest("agent@example.com", "S3cretPass"));

    assertThat(response).isEqualTo(new TokenResponse("jwt-value", "Bearer", 1800));
  }

  @Test
  void loginPropagatesInvalidCredentials() {
    when(userManager.authenticate("ghost@example.com", "x"))
        .thenThrow(new DomainException(ErrorCode.AUTH_INVALID_CREDENTIALS));

    assertThatThrownBy(() -> authService.login(new LoginRequest("ghost@example.com", "x")))
        .isInstanceOfSatisfying(
            DomainException.class,
            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AUTH_INVALID_CREDENTIALS));
  }
}
