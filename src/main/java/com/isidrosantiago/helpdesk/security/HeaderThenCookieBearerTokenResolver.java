package com.isidrosantiago.helpdesk.security;

import com.isidrosantiago.helpdesk.constants.AppConstants;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.util.StringUtils;
import org.springframework.web.util.WebUtils;

/**
 * Reads the access token from the {@code Authorization: Bearer} header and, only when that header
 * is absent, from the auth cookie. A bad header never falls back to the cookie, so a caller cannot
 * send a deliberately broken header to switch identities.
 */
public class HeaderThenCookieBearerTokenResolver implements BearerTokenResolver {

  private final BearerTokenResolver headerResolver = new DefaultBearerTokenResolver();

  @Override
  public String resolve(HttpServletRequest request) {
    if (request.getHeader(HttpHeaders.AUTHORIZATION) != null) {
      try {
        return headerResolver.resolve(request);
      } catch (OAuth2AuthenticationException e) {
        throw new InvalidBearerTokenException(e.getMessage(), e);
      }
    }
    Cookie cookie = WebUtils.getCookie(request, AppConstants.Cookie.NAME);
    return cookie != null && StringUtils.hasText(cookie.getValue()) ? cookie.getValue() : null;
  }
}
