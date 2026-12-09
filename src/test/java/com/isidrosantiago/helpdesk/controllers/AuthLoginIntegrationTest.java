package com.isidrosantiago.helpdesk.controllers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.isidrosantiago.helpdesk.IntegrationTest;
import com.isidrosantiago.helpdesk.IntegrationTestSupport;
import com.isidrosantiago.helpdesk.TestTokens;
import com.isidrosantiago.helpdesk.TestUsers;
import com.isidrosantiago.helpdesk.config.AuthCookieProperties;
import com.isidrosantiago.helpdesk.config.JwtProperties;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.entities.User;
import com.isidrosantiago.helpdesk.repositories.UserRepository;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class AuthLoginIntegrationTest {

  private static final String EMAIL = "login-agent@example.com";
  private static final String PASSWORD = TestUsers.PASSWORD;

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private JwtEncoder jwtEncoder;
  @Autowired private JwtProperties jwtProperties;
  @Autowired private AuthCookieProperties cookieProperties;

  private TestUsers users;
  private User agent;

  @BeforeEach
  void setUp() {
    users = new TestUsers(userRepository, passwordEncoder);
    agent = users.create(EMAIL, Role.AGENT);
  }

  @AfterEach
  void restoreSettings() {
    jwtProperties.setExpiration(Duration.ofHours(1));
    cookieProperties.setSecure(true);
    cookieProperties.setDomain(null);
  }

  private ResultActions login(String email, String password) throws Exception {
    String body = "{\"email\": \"" + email + "\", \"password\": \"" + password + "\"}";
    return mockMvc.perform(
        post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(body));
  }

  private static List<String> setCookies(ResultActions result) {
    MockHttpServletResponse response = result.andReturn().getResponse();
    return response.getHeaders("Set-Cookie");
  }

  // ---- Login with email and password ----

  @Test
  void successfulLoginReturnsATokenBody() throws Exception {
    login(EMAIL, PASSWORD)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accessToken").value(not(emptyString())))
        .andExpect(jsonPath("$.tokenType").value("Bearer"))
        .andExpect(jsonPath("$.expiresIn").value(greaterThan(0)));
  }

  @Test
  void emailIsMatchedCaseInsensitivelyAfterTrimming() throws Exception {
    login(" Login-Agent@Example.COM ", PASSWORD)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accessToken").value(not(emptyString())));
  }

  @Test
  void configuredLifetimeIsReported() throws Exception {
    jwtProperties.setExpiration(Duration.ofMinutes(30));

    login(EMAIL, PASSWORD)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.expiresIn").value(1800));
  }

  // ---- Login sets an HttpOnly auth cookie ----

  @Test
  void loginSetsTheAuthCookieMatchingTheBodyToken() throws Exception {
    ResultActions result = login(EMAIL, PASSWORD).andExpect(status().isOk());
    String token = IntegrationTestSupport.jsonField(result, "accessToken");

    List<String> cookies = setCookies(result);
    assertThat(cookies).hasSize(1);
    String cookie = cookies.get(0);
    assertThat(cookie)
        .startsWith("helpdesk_token=" + token + ";")
        .contains("HttpOnly")
        .contains("Secure")
        .contains("SameSite=Lax")
        .contains("Path=/")
        .contains("Max-Age=3600")
        .doesNotContain("Domain");
  }

  @Test
  void secureCanBeDisabledForLocalDevelopment() throws Exception {
    cookieProperties.setSecure(false);

    String cookie = setCookies(login(EMAIL, PASSWORD).andExpect(status().isOk())).get(0);

    assertThat(cookie).doesNotContain("Secure").contains("HttpOnly").contains("SameSite=Lax");
  }

  @Test
  void domainIsAddedWhenConfigured() throws Exception {
    cookieProperties.setDomain("example.com");

    String cookie = setCookies(login(EMAIL, PASSWORD).andExpect(status().isOk())).get(0);

    assertThat(cookie).contains("Domain=example.com");
  }

  @Test
  void loginSetsNoSessionCookie() throws Exception {
    List<String> cookies = setCookies(login(EMAIL, PASSWORD).andExpect(status().isOk()));

    assertThat(cookies).noneMatch(c -> c.contains("JSESSIONID"));
  }

  @Test
  void failedLoginSetsNoCookie() throws Exception {
    ResultActions result = login(EMAIL, "wrong-password").andExpect(status().isUnauthorized());

    assertThat(setCookies(result)).isEmpty();
  }

  // ---- Login failures do not reveal account state ----

  @Test
  void wrongPasswordUnknownEmailAndDeactivatedAccountAreIndistinguishable() throws Exception {
    users.create("login-former@example.com", Role.CLIENT, false);

    String wrongPassword = body(login(EMAIL, "wrong-password"));
    String unknownEmail = body(login("login-ghost@example.com", "whatever"));
    String deactivated = body(login("login-former@example.com", PASSWORD));

    for (String body : List.of(wrongPassword, unknownEmail, deactivated)) {
      assertThat(body).contains("\"code\":\"AUTH_INVALID_CREDENTIALS\"").contains("\"status\":401");
    }
    assertThat(stripVolatile(unknownEmail)).isEqualTo(stripVolatile(wrongPassword));
    assertThat(stripVolatile(deactivated)).isEqualTo(stripVolatile(wrongPassword));
  }

  private String body(ResultActions result) throws Exception {
    return result
        .andExpect(status().isUnauthorized())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  // The timestamp differs between responses; everything else must match.
  private static String stripVolatile(String json) {
    return json.replaceAll("\"timestamp\":\"[^\"]*\"", "");
  }

  @Test
  void veryLongPasswordIsRejectedAsInvalidCredentialsNotAServerError() throws Exception {
    login(EMAIL, "x".repeat(200))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("AUTH_INVALID_CREDENTIALS"));
  }

  // ---- Request validation ----

  @Test
  void missingPasswordIsAValidationFailure() throws Exception {
    mockMvc
        .perform(
            post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"" + EMAIL + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[?(@.field=='password')]").exists());
  }

  // ---- Public endpoint ----

  @Test
  void loginWorksWhenAStaleExpiredCookieIsSent() throws Exception {
    String expired = TestTokens.expired(jwtEncoder, agent.getId(), "AGENT");

    mockMvc
        .perform(
            post("/auth/login")
                .cookie(new Cookie("helpdesk_token", expired))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"" + EMAIL + "\", \"password\": \"" + PASSWORD + "\"}"))
        .andExpect(status().isOk());
  }

  // ---- Credentials are never exposed ----

  @Test
  void storedPasswordIsHashedAndNeverInTheResponse() throws Exception {
    User stored = userRepository.findByEmail(EMAIL).orElseThrow();
    assertThat(stored.getPasswordHash()).isNotEqualTo(PASSWORD);
    assertThat(passwordEncoder.matches(PASSWORD, stored.getPasswordHash())).isTrue();

    String response = login(EMAIL, PASSWORD).andReturn().getResponse().getContentAsString();
    assertThat(response).doesNotContain(PASSWORD).doesNotContain(stored.getPasswordHash());
  }
}
