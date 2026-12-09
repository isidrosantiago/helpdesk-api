package com.isidrosantiago.helpdesk.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.managers.UserManager;
import com.isidrosantiago.helpdesk.repositories.UserAuthStatus;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.transaction.CannotCreateTransactionException;

@ExtendWith(MockitoExtension.class)
class ActiveUserJwtAuthenticationConverterTest {

  @Mock private UserManager userManager;

  private Jwt jwt(String subject, String roleClaim) {
    return Jwt.withTokenValue("token")
        .header("alg", "HS256")
        .subject(subject)
        .claim("role", roleClaim)
        .issuedAt(Instant.now())
        .expiresAt(Instant.now().plusSeconds(60))
        .build();
  }

  private ActiveUserJwtAuthenticationConverter converter() {
    return new ActiveUserJwtAuthenticationConverter(userManager);
  }

  @Test
  void activeUserBecomesAnAuthenticatedUserPrincipalWithTheDatabaseRole() {
    // The token says CLIENT, the database says AGENT: the database wins.
    when(userManager.findAuthStatus(7L))
        .thenReturn(Optional.of(new UserAuthStatus(7L, "agent@example.com", Role.AGENT, true)));

    Authentication authentication = converter().convert(jwt("7", "CLIENT"));

    assertThat(authentication.isAuthenticated()).isTrue();
    assertThat(authentication.getPrincipal())
        .isEqualTo(new AuthenticatedUser(7L, "agent@example.com", Role.AGENT));
    assertThat(authentication.getAuthorities())
        .extracting("authority")
        .containsExactly("ROLE_AGENT");
  }

  @Test
  void missingUserIsRejectedAsAnInvalidToken() {
    when(userManager.findAuthStatus(8L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> converter().convert(jwt("8", "CLIENT")))
        .isInstanceOf(InvalidBearerTokenException.class);
  }

  @Test
  void inactiveUserIsRejectedAsAnInvalidToken() {
    when(userManager.findAuthStatus(9L))
        .thenReturn(Optional.of(new UserAuthStatus(9L, "gone@example.com", Role.CLIENT, false)));

    assertThatThrownBy(() -> converter().convert(jwt("9", "CLIENT")))
        .isInstanceOf(InvalidBearerTokenException.class);
  }

  @Test
  void nonNumericSubjectIsRejectedAsAnInvalidToken() {
    assertThatThrownBy(() -> converter().convert(jwt("abc", "CLIENT")))
        .isInstanceOf(InvalidBearerTokenException.class);
    assertThatThrownBy(() -> converter().convert(jwt(null, "CLIENT")))
        .isInstanceOf(InvalidBearerTokenException.class);
  }

  @Test
  void aFailingLookupIsNotBlamedOnTheToken() {
    RuntimeException databaseFailure = new CannotCreateTransactionException("db down");
    when(userManager.findAuthStatus(10L)).thenThrow(databaseFailure);

    assertThatThrownBy(() -> converter().convert(jwt("10", "CLIENT")))
        .isInstanceOf(AuthenticationUnavailableException.class)
        .isNotInstanceOf(InvalidBearerTokenException.class)
        .hasCause(databaseFailure);
  }
}
