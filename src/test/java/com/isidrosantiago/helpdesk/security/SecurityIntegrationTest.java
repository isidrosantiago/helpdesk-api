package com.isidrosantiago.helpdesk.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.isidrosantiago.helpdesk.IntegrationTest;
import com.isidrosantiago.helpdesk.TestSettings;
import com.isidrosantiago.helpdesk.TestTokens;
import com.isidrosantiago.helpdesk.entities.User;
import com.isidrosantiago.helpdesk.managers.TokenManager;
import com.isidrosantiago.helpdesk.repositories.UserRepository;
import jakarta.servlet.http.Cookie;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class SecurityIntegrationTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private JwtEncoder jwtEncoder;
  @Autowired private TokenManager tokenManager;
  @Autowired private UserRepository userRepository;

  private User admin() {
    return userRepository.findByEmail(TestSettings.ADMIN_EMAIL).orElseThrow();
  }

  private static void assertUnauthenticated(ResultActions result) throws Exception {
    result
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("AUTH_UNAUTHENTICATED"))
        .andExpect(jsonPath("$.status").value(401));
  }

  @Test
  void noTokenIsUnauthenticated() throws Exception {
    assertUnauthenticated(mockMvc.perform(get("/users/me")));
  }

  @Test
  void spanishMessageWhenRequested() throws Exception {
    mockMvc
        .perform(get("/users/me").header("Accept-Language", "es"))
        .andExpect(status().isUnauthorized())
        .andExpect(
            jsonPath("$.message")
                .value("Se requiere autenticación, o el token es inválido o ha expirado."));
  }

  @Test
  void malformedTokenIsUnauthenticated() throws Exception {
    assertUnauthenticated(
        mockMvc.perform(get("/users/me").header("Authorization", "Bearer not.a.jwt")));
    assertUnauthenticated(mockMvc.perform(get("/users/me").header("Authorization", "Bearer !!!")));
  }

  @Test
  void tamperedTokenIsUnauthenticated() throws Exception {
    String[] parts = tokenManager.issue(admin()).token().split("\\.");
    String forged =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(
                ("{\"sub\":\""
                        + admin().getId()
                        + "\",\"role\":\"ADMIN\",\"iss\":\"helpdesk-api\",\"exp\":"
                        + (System.currentTimeMillis() / 1000 + 7200)
                        + "}")
                    .getBytes());
    String tampered = parts[0] + "." + forged + "." + parts[2];

    assertUnauthenticated(
        mockMvc.perform(get("/users/me").header("Authorization", "Bearer " + tampered)));
  }

  @Test
  void expiredTokenIsUnauthenticatedFromHeaderAndCookie() throws Exception {
    String expired = TestTokens.expired(jwtEncoder, admin().getId(), "ADMIN");

    assertUnauthenticated(
        mockMvc.perform(get("/users/me").header("Authorization", "Bearer " + expired)));
    assertUnauthenticated(
        mockMvc.perform(get("/users/me").cookie(new Cookie("helpdesk_token", expired))));
  }

  @Test
  void anAcceptHeaderWeCannotSatisfyIsNotAcceptableNotAServerError() throws Exception {
    String token = tokenManager.issue(admin()).token();

    mockMvc
        .perform(
            get("/users/me")
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/xml"))
        .andExpect(status().isNotAcceptable())
        .andExpect(jsonPath("$.code").value("REQUEST_REJECTED"))
        .andExpect(jsonPath("$.status").value(406));
  }

  @Test
  void unknownPathWithoutATokenIsUnauthenticated() throws Exception {
    assertUnauthenticated(mockMvc.perform(get("/does-not-exist")));
  }

  @Test
  void unauthenticatedResponsesSetNoSessionOrAnyCookie() throws Exception {
    mockMvc
        .perform(get("/users/me"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().doesNotExist("Set-Cookie"));
  }

  @Test
  void preflightFromAnAllowedOriginIsAnsweredWithoutAuthentication() throws Exception {
    mockMvc
        .perform(
            options("/users")
                .header("Origin", TestSettings.ALLOWED_ORIGIN)
                .header("Access-Control-Request-Method", "POST"))
        .andExpect(status().isOk())
        .andExpect(header().string("Access-Control-Allow-Origin", TestSettings.ALLOWED_ORIGIN))
        .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
  }

  @Test
  void preflightFromADisallowedOriginGetsNoCorsHeaders() throws Exception {
    mockMvc
        .perform(
            options("/users")
                .header("Origin", TestSettings.DISALLOWED_ORIGIN)
                .header("Access-Control-Request-Method", "POST"))
        .andExpect(header().doesNotExist("Access-Control-Allow-Origin"))
        .andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));
  }
}
