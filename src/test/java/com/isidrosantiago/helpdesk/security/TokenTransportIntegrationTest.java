package com.isidrosantiago.helpdesk.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.isidrosantiago.helpdesk.IntegrationTest;
import com.isidrosantiago.helpdesk.IntegrationTestSupport;
import com.isidrosantiago.helpdesk.TestSettings;
import com.isidrosantiago.helpdesk.TestTokens;
import com.isidrosantiago.helpdesk.TestUsers;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.entities.User;
import com.isidrosantiago.helpdesk.repositories.UserRepository;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Token transport (header vs cookie), logout and the Origin-based CSRF check, with real logins. */
@IntegrationTest
class TokenTransportIntegrationTest {

  private static final String USER_A = "transport-a@example.com";
  private static final String USER_B = "transport-b@example.com";
  private static final String TARGET = "transport-target@example.com";

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private JwtEncoder jwtEncoder;

  private User userA;
  private User target;

  @BeforeEach
  void setUp() {
    TestUsers users = new TestUsers(userRepository, passwordEncoder);
    userA = users.create(USER_A, Role.AGENT);
    users.create(USER_B, Role.CLIENT);
    target = users.create(TARGET, Role.AGENT);
  }

  private ResultActions loginRequest(String email, String password, String origin)
      throws Exception {
    var request =
        post("/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\": \"" + email + "\", \"password\": \"" + password + "\"}");
    if (origin != null) {
      request.header("Origin", origin);
    }
    return mockMvc.perform(request);
  }

  private String token(String email) throws Exception {
    return IntegrationTestSupport.jsonField(
        loginRequest(email, TestUsers.PASSWORD, null).andExpect(status().isOk()), "accessToken");
  }

  private String adminToken() throws Exception {
    return IntegrationTestSupport.jsonField(
        loginRequest(TestSettings.ADMIN_EMAIL, TestSettings.ADMIN_PASSWORD, null)
            .andExpect(status().isOk()),
        "accessToken");
  }

  // ---- Token is read from the header first, then the cookie ----

  @Test
  void authenticatesWithTheLoginCookieAlone() throws Exception {
    // The cookie the server sets at login is exactly what a browser would send back.
    String setCookie =
        loginRequest(USER_A, TestUsers.PASSWORD, null)
            .andReturn()
            .getResponse()
            .getHeader("Set-Cookie");
    String cookieValue = setCookie.substring("helpdesk_token=".length(), setCookie.indexOf(';'));

    mockMvc
        .perform(get("/users/me").cookie(new Cookie("helpdesk_token", cookieValue)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value(USER_A));
  }

  @Test
  void headerTakesPrecedenceOverTheCookie() throws Exception {
    String tokenA = token(USER_A);
    String tokenB = token(USER_B);

    mockMvc
        .perform(
            get("/users/me")
                .cookie(new Cookie("helpdesk_token", tokenA))
                .header("Authorization", "Bearer " + tokenB))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value(USER_B));
  }

  @Test
  void invalidHeaderDoesNotFallBackToAValidCookie() throws Exception {
    mockMvc
        .perform(
            get("/users/me")
                .cookie(new Cookie("helpdesk_token", token(USER_A)))
                .header("Authorization", "Bearer not.a.valid.token"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("AUTH_UNAUTHENTICATED"));
  }

  @Test
  void expiredCookieTokenIsRejected() throws Exception {
    String expired = TestTokens.expired(jwtEncoder, userA.getId(), "AGENT");

    mockMvc
        .perform(get("/users/me").cookie(new Cookie("helpdesk_token", expired)))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("AUTH_UNAUTHENTICATED"));
  }

  @Test
  void aTokenThatExpiredSecondsAgoIsRejectedWithNoClockSkew() throws Exception {
    // Expired 30 s ago: inside Spring's default 60 s skew, so only a zero skew rejects it.
    String justExpired =
        TestTokens.signed(
            jwtEncoder,
            userA.getId(),
            "AGENT",
            Instant.now().minus(Duration.ofSeconds(90)),
            Duration.ofSeconds(60));

    mockMvc
        .perform(get("/users/me").header("Authorization", "Bearer " + justExpired))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("AUTH_UNAUTHENTICATED"));
    mockMvc
        .perform(get("/users/me").cookie(new Cookie("helpdesk_token", justExpired)))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("AUTH_UNAUTHENTICATED"));
  }

  @Test
  void authenticatedRequestsSetNoCookieAndNoSession() throws Exception {
    mockMvc
        .perform(get("/users/me").header("Authorization", "Bearer " + token(USER_A)))
        .andExpect(status().isOk())
        .andExpect(header().doesNotExist("Set-Cookie"));
  }

  // ---- Logout clears the auth cookie ----

  @Test
  void logoutWithAValidCookieExpiresIt() throws Exception {
    mockMvc
        .perform(post("/auth/logout").cookie(new Cookie("helpdesk_token", token(USER_A))))
        .andExpect(status().isNoContent())
        .andExpect(
            result -> {
              String cookie = result.getResponse().getHeader("Set-Cookie");
              assertThat(cookie)
                  .startsWith("helpdesk_token=;")
                  .contains("Max-Age=0")
                  .contains("Path=/")
                  .contains("HttpOnly")
                  .contains("SameSite=Lax");
            });
  }

  @Test
  void logoutWithoutATokenStillExpiresTheCookie() throws Exception {
    mockMvc
        .perform(post("/auth/logout"))
        .andExpect(status().isNoContent())
        .andExpect(
            result ->
                assertThat(result.getResponse().getHeader("Set-Cookie"))
                    .startsWith("helpdesk_token=;")
                    .contains("Max-Age=0"));
  }

  @Test
  void logoutDoesNotRevokeTheToken() throws Exception {
    String copied = token(USER_A);

    mockMvc
        .perform(post("/auth/logout").cookie(new Cookie("helpdesk_token", copied)))
        .andExpect(status().isNoContent());

    mockMvc
        .perform(get("/users/me").header("Authorization", "Bearer " + copied))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value(USER_A));
  }

  // ---- State-changing requests from untrusted origins are rejected ----

  @Test
  void forgedCrossSiteRequestIsRejectedAndLeavesTheUserUnchanged() throws Exception {
    String adminCookie = adminToken();

    mockMvc
        .perform(
            patch("/users/" + target.getId())
                .cookie(new Cookie("helpdesk_token", adminCookie))
                .header("Origin", TestSettings.DISALLOWED_ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\": false}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("AUTH_ORIGIN_NOT_ALLOWED"));

    assertThat(userRepository.findById(target.getId()).orElseThrow().isActive()).isTrue();
  }

  @Test
  void forgedRequestIsRejectedBeforeAuthenticationEvenWithoutAToken() throws Exception {
    mockMvc
        .perform(
            patch("/users/" + target.getId())
                .header("Origin", TestSettings.DISALLOWED_ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\": false}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("AUTH_ORIGIN_NOT_ALLOWED"));
  }

  @Test
  void loginAndLogoutAlsoRejectDisallowedOrigins() throws Exception {
    loginRequest(USER_A, TestUsers.PASSWORD, TestSettings.DISALLOWED_ORIGIN)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("AUTH_ORIGIN_NOT_ALLOWED"))
        .andExpect(header().doesNotExist("Set-Cookie"));

    mockMvc
        .perform(post("/auth/logout").header("Origin", TestSettings.DISALLOWED_ORIGIN))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("AUTH_ORIGIN_NOT_ALLOWED"));
  }

  @Test
  void rejectionIsLocalized() throws Exception {
    mockMvc
        .perform(
            post("/auth/logout")
                .header("Origin", TestSettings.DISALLOWED_ORIGIN)
                .header("Accept-Language", "es"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.message").value("El origen de esta solicitud no está permitido."));
  }

  @Test
  void allowedOriginCanLogIn() throws Exception {
    loginRequest(USER_A, TestUsers.PASSWORD, TestSettings.ALLOWED_ORIGIN)
        .andExpect(status().isOk())
        .andExpect(header().string("Access-Control-Allow-Origin", TestSettings.ALLOWED_ORIGIN))
        .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
  }

  @Test
  void requestWithoutAnOriginIsNotRejectedByTheOriginCheck() throws Exception {
    mockMvc
        .perform(
            patch("/users/" + target.getId())
                .header("Authorization", "Bearer " + adminToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\": false}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(false));
  }

  @Test
  void safeMethodsFromADisallowedOriginAreLeftToCorsAndDoNotChangeState() throws Exception {
    // The origin filter only guards POST/PUT/PATCH/DELETE. A GET or HEAD from a disallowed origin
    // gets no CORS grant, and Spring's CORS processing (not our AUTH_ORIGIN_NOT_ALLOWED) refuses
    // it, so the browser page can never read the response.
    String adminToken = adminToken();
    boolean activeBefore = userRepository.findById(target.getId()).orElseThrow().isActive();

    mockMvc
        .perform(
            get("/users/" + target.getId())
                .header("Authorization", "Bearer " + adminToken)
                .header("Origin", TestSettings.DISALLOWED_ORIGIN))
        .andExpect(status().isForbidden())
        .andExpect(content().string("Invalid CORS request"))
        .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    mockMvc
        .perform(
            head("/users/" + target.getId())
                .header("Authorization", "Bearer " + adminToken)
                .header("Origin", TestSettings.DISALLOWED_ORIGIN))
        .andExpect(status().isForbidden())
        .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));

    assertThat(userRepository.findById(target.getId()).orElseThrow().isActive())
        .isEqualTo(activeBefore);
  }

  @Test
  void safeMethodsFromAnAllowedOriginAreServed() throws Exception {
    mockMvc
        .perform(
            get("/users/" + target.getId())
                .header("Authorization", "Bearer " + adminToken())
                .header("Origin", TestSettings.ALLOWED_ORIGIN))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value(TARGET))
        .andExpect(header().string("Access-Control-Allow-Origin", TestSettings.ALLOWED_ORIGIN));
  }
}
