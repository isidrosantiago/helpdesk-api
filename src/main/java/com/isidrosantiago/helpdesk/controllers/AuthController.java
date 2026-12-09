package com.isidrosantiago.helpdesk.controllers;

import com.isidrosantiago.helpdesk.dtos.LoginRequest;
import com.isidrosantiago.helpdesk.dtos.TokenResponse;
import com.isidrosantiago.helpdesk.security.AuthCookieFactory;
import com.isidrosantiago.helpdesk.services.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public endpoints to obtain and clear the access token. */
@Slf4j
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

  private final AuthService authService;
  private final AuthCookieFactory cookieFactory;

  @PostMapping("/login")
  @PreAuthorize("permitAll()")
  public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
    TokenResponse token = authService.login(request);
    return ResponseEntity.ok()
        .header(
            HttpHeaders.SET_COOKIE,
            cookieFactory.create(token.accessToken(), token.expiresIn()).toString())
        .body(token);
  }

  /** Clears the cookie. The token itself is not revoked and stays valid until it expires. */
  @PostMapping("/logout")
  @PreAuthorize("permitAll()")
  public ResponseEntity<Void> logout() {
    log.info("Logout: auth cookie cleared");
    return ResponseEntity.noContent()
        .header(HttpHeaders.SET_COOKIE, cookieFactory.expire().toString())
        .build();
  }
}
