package com.isidrosantiago.helpdesk.services;

import com.isidrosantiago.helpdesk.constants.AppConstants;
import com.isidrosantiago.helpdesk.dtos.LoginRequest;
import com.isidrosantiago.helpdesk.dtos.TokenResponse;
import com.isidrosantiago.helpdesk.entities.User;
import com.isidrosantiago.helpdesk.managers.IssuedToken;
import com.isidrosantiago.helpdesk.managers.TokenManager;
import com.isidrosantiago.helpdesk.managers.UserManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

  private final UserManager userManager;
  private final TokenManager tokenManager;

  public TokenResponse login(LoginRequest request) {
    User user = userManager.authenticate(request.email(), request.password());
    IssuedToken issued = tokenManager.issue(user);
    log.info("Login succeeded for user id={}", user.getId());
    return new TokenResponse(issued.token(), AppConstants.Jwt.TOKEN_TYPE, issued.expiresIn());
  }
}
