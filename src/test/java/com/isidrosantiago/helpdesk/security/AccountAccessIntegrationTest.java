package com.isidrosantiago.helpdesk.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.MockMvc;

/** Per-request account checks and role-based authorization. */
@IntegrationTest
class AccountAccessIntegrationTest {

  private static final String AGENT = "access-agent@example.com";
  private static final String CLIENT = "access-client@example.com";

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private JwtEncoder jwtEncoder;

  private TestUsers users;
  private User agent;

  @BeforeEach
  void setUp() {
    users = new TestUsers(userRepository, passwordEncoder);
    agent = users.create(AGENT, Role.AGENT);
    users.create(CLIENT, Role.CLIENT);
  }

  private String token(String email, String password) throws Exception {
    return IntegrationTestSupport.jsonField(
        mockMvc
            .perform(
                post("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\": \"" + email + "\", \"password\": \"" + password + "\"}"))
            .andExpect(status().isOk()),
        "accessToken");
  }

  private void setActive(Long userId, boolean active) throws Exception {
    mockMvc
        .perform(
            patch("/users/" + userId)
                .header(
                    "Authorization",
                    "Bearer " + token(TestSettings.ADMIN_EMAIL, TestSettings.ADMIN_PASSWORD))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\": " + active + "}"))
        .andExpect(status().isOk());
  }

  // ---- Deactivated or removed accounts lose access immediately ----

  @Test
  void tokenStopsWorkingWhenTheUserIsDeactivatedAndWorksAgainAfterReactivation() throws Exception {
    String token = token(AGENT, TestUsers.PASSWORD);
    mockMvc
        .perform(get("/users/me").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk());

    setActive(agent.getId(), false);

    mockMvc
        .perform(get("/users/me").header("Authorization", "Bearer " + token))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("AUTH_UNAUTHENTICATED"));

    setActive(agent.getId(), true);

    mockMvc
        .perform(get("/users/me").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value(AGENT));
  }

  @Test
  void tokenOfARemovedAccountIsRejected() throws Exception {
    String token = token(AGENT, TestUsers.PASSWORD);
    userRepository.deleteById(agent.getId());

    mockMvc
        .perform(get("/users/me").header("Authorization", "Bearer " + token))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("AUTH_UNAUTHENTICATED"));
  }

  @Test
  void deactivatedUsersCookieTokenIsRejectedToo() throws Exception {
    String token = token(AGENT, TestUsers.PASSWORD);
    setActive(agent.getId(), false);

    mockMvc
        .perform(get("/users/me").cookie(new jakarta.servlet.http.Cookie("helpdesk_token", token)))
        .andExpect(status().isUnauthorized());
  }

  // ---- Role-based authorization ----

  @Test
  void clientCallingAnAdminEndpointIsForbidden() throws Exception {
    mockMvc
        .perform(
            get("/users").header("Authorization", "Bearer " + token(CLIENT, TestUsers.PASSWORD)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("AUTH_FORBIDDEN"))
        .andExpect(jsonPath("$.status").value(403));
  }

  @Test
  void forbiddenMessageIsInSpanishWhenRequested() throws Exception {
    mockMvc
        .perform(
            get("/users")
                .header("Authorization", "Bearer " + token(CLIENT, TestUsers.PASSWORD))
                .header("Accept-Language", "es"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("AUTH_FORBIDDEN"))
        .andExpect(jsonPath("$.message").value("No tienes permiso para realizar esta acción."));
  }

  @Test
  void roleComesFromTheAccountNotFromTheTokenClaim() throws Exception {
    User client = userRepository.findByEmail(CLIENT).orElseThrow();
    // A validly signed token that claims ADMIN for an account that is a CLIENT.
    String claimsAdmin =
        TestTokens.signed(jwtEncoder, client.getId(), "ADMIN", Instant.now(), Duration.ofHours(1));

    mockMvc
        .perform(get("/users").header("Authorization", "Bearer " + claimsAdmin))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("AUTH_FORBIDDEN"));
  }
}
