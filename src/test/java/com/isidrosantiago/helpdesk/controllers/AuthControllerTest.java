package com.isidrosantiago.helpdesk.controllers;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.isidrosantiago.helpdesk.ControllerTest;
import com.isidrosantiago.helpdesk.TestTokens;
import com.isidrosantiago.helpdesk.dtos.LoginRequest;
import com.isidrosantiago.helpdesk.dtos.TokenResponse;
import com.isidrosantiago.helpdesk.exceptions.DomainException;
import com.isidrosantiago.helpdesk.exceptions.ErrorCode;
import com.isidrosantiago.helpdesk.managers.UserManager;
import com.isidrosantiago.helpdesk.services.AuthService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@ControllerTest(AuthController.class)
class AuthControllerTest {

  private static final String LOGIN_BODY =
      "{\"email\": \"agent@example.com\", \"password\": \"S3cretPass\"}";

  @Autowired private MockMvc mockMvc;
  @Autowired private JwtEncoder jwtEncoder;
  @MockitoBean private AuthService authService;
  @MockitoBean private UserManager userManager;

  @Test
  void loginReturnsTheTokenBodyAndTheAuthCookie() throws Exception {
    when(authService.login(new LoginRequest("agent@example.com", "S3cretPass")))
        .thenReturn(new TokenResponse("jwt-value", "Bearer", 3600));

    mockMvc
        .perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accessToken").value("jwt-value"))
        .andExpect(jsonPath("$.tokenType").value("Bearer"))
        .andExpect(jsonPath("$.expiresIn").value(3600))
        .andExpect(header().string("Set-Cookie", containsString("helpdesk_token=jwt-value")))
        .andExpect(header().string("Set-Cookie", containsString("HttpOnly")))
        .andExpect(header().string("Set-Cookie", containsString("Secure")))
        .andExpect(header().string("Set-Cookie", containsString("SameSite=Lax")))
        .andExpect(header().string("Set-Cookie", containsString("Path=/")))
        .andExpect(header().string("Set-Cookie", containsString("Max-Age=3600")))
        .andExpect(header().string("Set-Cookie", not(containsString("Domain"))));
  }

  @Test
  void loginWithAMissingPasswordIsAValidationFailureWithoutACookie() throws Exception {
    mockMvc
        .perform(
            post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"agent@example.com\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[?(@.field=='password')]").exists())
        .andExpect(header().doesNotExist("Set-Cookie"));
  }

  @Test
  void loginWithBlankFieldsListsBothFields() throws Exception {
    mockMvc
        .perform(
            post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \" \", \"password\": \"\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[?(@.field=='email')]").exists())
        .andExpect(jsonPath("$.errors[?(@.field=='password')]").exists());
  }

  @Test
  void invalidCredentialsAreUnauthorizedWithoutACookie() throws Exception {
    when(authService.login(any()))
        .thenThrow(new DomainException(ErrorCode.AUTH_INVALID_CREDENTIALS));

    mockMvc
        .perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("AUTH_INVALID_CREDENTIALS"))
        .andExpect(header().doesNotExist("Set-Cookie"))
        .andExpect(content().string(not(containsString("S3cretPass"))));
  }

  @Test
  void loginSucceedsEvenWhenAnExpiredCookieIsSent() throws Exception {
    when(authService.login(any())).thenReturn(new TokenResponse("new-token", "Bearer", 3600));
    String expired = TestTokens.expired(jwtEncoder, 1L, "AGENT");

    mockMvc
        .perform(
            post("/auth/login")
                .cookie(new Cookie("helpdesk_token", expired))
                .contentType(MediaType.APPLICATION_JSON)
                .content(LOGIN_BODY))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accessToken").value("new-token"));
  }

  // ---- logout ----

  @Test
  void logoutWithoutATokenIsNoContentAndExpiresTheCookie() throws Exception {
    mockMvc
        .perform(post("/auth/logout"))
        .andExpect(status().isNoContent())
        .andExpect(header().string("Set-Cookie", containsString("helpdesk_token=;")))
        .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")))
        .andExpect(header().string("Set-Cookie", containsString("Path=/")))
        .andExpect(header().string("Set-Cookie", containsString("HttpOnly")))
        .andExpect(header().string("Set-Cookie", containsString("SameSite=Lax")))
        .andExpect(header().string("Set-Cookie", containsString("Secure")));
  }

  @Test
  void logoutWithACookieTokenIsNoContent() throws Exception {
    mockMvc
        .perform(post("/auth/logout").cookie(new Cookie("helpdesk_token", "some-token-value")))
        .andExpect(status().isNoContent())
        .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")));
  }

  @Test
  void logoutWithAnExpiredTokenStillSucceeds() throws Exception {
    String expired = TestTokens.expired(jwtEncoder, 1L, "AGENT");

    mockMvc
        .perform(post("/auth/logout").cookie(new Cookie("helpdesk_token", expired)))
        .andExpect(status().isNoContent())
        .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")));
    mockMvc
        .perform(post("/auth/logout").header("Authorization", "Bearer " + expired))
        .andExpect(status().isNoContent());
  }
}
