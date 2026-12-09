package com.isidrosantiago.helpdesk.security;

import com.isidrosantiago.helpdesk.managers.UserManager;
import com.isidrosantiago.helpdesk.repositories.UserAuthStatus;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

/**
 * Turns a verified JWT into an authentication by looking up the user's current account. A missing
 * or deactivated user is rejected even when the token itself is valid, and the role comes from the
 * database rather than the token. If the lookup itself fails (for example the database is down) the
 * token is not blamed: the failure becomes an {@link AuthenticationUnavailableException}.
 */
@Slf4j
@RequiredArgsConstructor
public class ActiveUserJwtAuthenticationConverter
    implements Converter<Jwt, AbstractAuthenticationToken> {

  private static final String ROLE_PREFIX = "ROLE_";

  private final UserManager userManager;

  @Override
  public AbstractAuthenticationToken convert(Jwt jwt) {
    Long userId = parseUserId(jwt);
    UserAuthStatus status =
        findAuthStatus(userId)
            .filter(UserAuthStatus::active)
            .orElseThrow(() -> new InvalidBearerTokenException("The account is not active"));
    AuthenticatedUser principal = new AuthenticatedUser(status.id(), status.email(), status.role());
    return UsernamePasswordAuthenticationToken.authenticated(
        principal, jwt, List.of(new SimpleGrantedAuthority(ROLE_PREFIX + status.role().name())));
  }

  private Optional<UserAuthStatus> findAuthStatus(Long userId) {
    try {
      return userManager.findAuthStatus(userId);
    } catch (RuntimeException e) {
      // Only the user id is logged, never the token.
      log.error("Could not look up user id={} while authenticating a request", userId, e);
      throw new AuthenticationUnavailableException("The user lookup failed", e);
    }
  }

  private static Long parseUserId(Jwt jwt) {
    try {
      return Long.valueOf(jwt.getSubject());
    } catch (NumberFormatException e) {
      throw new InvalidBearerTokenException("The token subject is not a user id");
    }
  }
}
