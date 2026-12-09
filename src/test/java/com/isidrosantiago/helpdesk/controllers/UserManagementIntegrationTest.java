package com.isidrosantiago.helpdesk.controllers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.isidrosantiago.helpdesk.IntegrationTest;
import com.isidrosantiago.helpdesk.IntegrationTestSupport;
import com.isidrosantiago.helpdesk.TestSettings;
import com.isidrosantiago.helpdesk.TestUsers;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.entities.User;
import com.isidrosantiago.helpdesk.repositories.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The user-management scenarios, driven through the API with tokens from real logins. */
@IntegrationTest
class UserManagementIntegrationTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private PasswordEncoder passwordEncoder;

  private TestUsers users;
  private User admin;

  @BeforeEach
  void setUp() {
    // Other test classes recreate the users they need, so only the seeded admin is kept.
    userRepository.findAll().stream()
        .filter(u -> !TestSettings.ADMIN_EMAIL.equals(u.getEmail()))
        .forEach(userRepository::delete);
    userRepository.flush();
    users = new TestUsers(userRepository, passwordEncoder);
    admin = userRepository.findByEmail(TestSettings.ADMIN_EMAIL).orElseThrow();
  }

  private ResultActions login(String email, String password) throws Exception {
    return mockMvc.perform(
        post("/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\": \"" + email + "\", \"password\": \"" + password + "\"}"));
  }

  private String bearer(String email, String password) throws Exception {
    return "Bearer "
        + IntegrationTestSupport.jsonField(
            login(email, password).andExpect(status().isOk()), "accessToken");
  }

  private String adminAuth() throws Exception {
    return bearer(TestSettings.ADMIN_EMAIL, TestSettings.ADMIN_PASSWORD);
  }

  private ResultActions json(MockHttpServletRequestBuilder request, String auth, String body)
      throws Exception {
    return mockMvc.perform(
        request
            .header("Authorization", auth)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private static String createBody(String name, String email, String password, String role) {
    return "{\"name\": \"%s\", \"email\": \"%s\", \"password\": \"%s\", \"role\": \"%s\"}"
        .formatted(name, email, password, role);
  }

  // ---- User account data ----

  @Test
  void userResponseHasTheDocumentedShapeAndNoPassword() throws Exception {
    User agent = users.create("shape@example.com", Role.AGENT);

    mockMvc
        .perform(get("/users/" + agent.getId()).header("Authorization", adminAuth()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(agent.getId()))
        .andExpect(jsonPath("$.name").exists())
        .andExpect(jsonPath("$.email").value("shape@example.com"))
        .andExpect(jsonPath("$.role").value("AGENT"))
        .andExpect(jsonPath("$.active").value(true))
        .andExpect(jsonPath("$.createdAt").exists())
        .andExpect(jsonPath("$.updatedAt").exists())
        .andExpect(jsonPath("$.password").doesNotExist())
        .andExpect(jsonPath("$.passwordHash").doesNotExist())
        .andExpect(jsonPath("$.password_hash").doesNotExist());
  }

  // ---- Admin creates users ----

  @Test
  void adminCreatesAnAgentWhoCanThenLogIn() throws Exception {
    json(post("/users"), adminAuth(), createBody("Ana", "Ana@Example.com", "S3cretPass", "AGENT"))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", endsWith("/users/" + idOf("ana@example.com"))))
        .andExpect(jsonPath("$.email").value("ana@example.com"))
        .andExpect(jsonPath("$.role").value("AGENT"))
        .andExpect(jsonPath("$.active").value(true))
        .andExpect(jsonPath("$.password").doesNotExist());

    login("ana@example.com", "S3cretPass").andExpect(status().isOk());
  }

  @Test
  void anEmailWithSurroundingWhitespaceIsStoredTrimmedAndNormalized() throws Exception {
    json(
            post("/users"),
            adminAuth(),
            createBody("Pat", "  Pat@Example.com ", "S3cretPass", "CLIENT"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.email").value("pat@example.com"));

    login("pat@example.com", "S3cretPass").andExpect(status().isOk());
  }

  private Long idOf(String email) {
    return userRepository.findByEmail(email).orElseThrow().getId();
  }

  @Test
  void storedPasswordOfACreatedUserIsAHash() throws Exception {
    json(post("/users"), adminAuth(), createBody("Ben", "ben@example.com", "S3cretPass", "CLIENT"))
        .andExpect(status().isCreated());

    String hash = userRepository.findByEmail("ben@example.com").orElseThrow().getPasswordHash();
    assertThat(hash).isNotEqualTo("S3cretPass");
    assertThat(passwordEncoder.matches("S3cretPass", hash)).isTrue();
  }

  @Test
  void nonAdminCannotCreateUsers() throws Exception {
    users.create("agent-creator@example.com", Role.AGENT);

    json(
            post("/users"),
            bearer("agent-creator@example.com", TestUsers.PASSWORD),
            createBody("Ana", "ana2@example.com", "S3cretPass", "CLIENT"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("AUTH_FORBIDDEN"));

    assertThat(userRepository.existsByEmail("ana2@example.com")).isFalse();
  }

  @Test
  void adminRoleCannotBeAssignedThroughTheApi() throws Exception {
    json(post("/users"), adminAuth(), createBody("Eve", "eve@example.com", "S3cretPass", "ADMIN"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("USER_ROLE_NOT_ALLOWED"));

    assertThat(userRepository.existsByEmail("eve@example.com")).isFalse();
  }

  @Test
  void duplicateEmailIsRejectedRegardlessOfCase() throws Exception {
    users.create("dup@example.com", Role.CLIENT);

    json(post("/users"), adminAuth(), createBody("Dup", "DUP@example.com", "S3cretPass", "CLIENT"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("USER_EMAIL_TAKEN"));
  }

  @Test
  void emailOfADeactivatedUserIsStillTaken() throws Exception {
    users.create("old@example.com", Role.CLIENT, false);

    json(post("/users"), adminAuth(), createBody("Old", "old@example.com", "S3cretPass", "CLIENT"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("USER_EMAIL_TAKEN"));
  }

  @Test
  void shortPasswordIsRejected() throws Exception {
    json(post("/users"), adminAuth(), createBody("Ana", "short@example.com", "1234567", "AGENT"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[?(@.field=='password')]").exists());
  }

  @Test
  void invalidEmailAndBlankNameAreRejected() throws Exception {
    json(post("/users"), adminAuth(), createBody(" ", "not-an-email", "S3cretPass", "AGENT"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[?(@.field=='email')]").exists())
        .andExpect(jsonPath("$.errors[?(@.field=='name')]").exists());
  }

  @Test
  void anEmailThatGrowsPastTheLimitWhenLowerCasedIsAValidationError() throws Exception {
    // "İ" (U+0130) lower-cases to two chars, so this 200-char address becomes 260 chars.
    String email = "İ".repeat(60) + "@" + "a".repeat(63) + "." + "b".repeat(63) + ".example.com";

    json(post("/users"), adminAuth(), createBody("Ana", email, "S3cretPass", "CLIENT"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[*].field", everyItem(is("email"))));
  }

  @Test
  void aValidEmailThatOnlyLowerCasingPushesPastTheLimitIsRejectedForItsSize() throws Exception {
    // A valid address before and after lower-casing: 240 chars that become 280.
    String email =
        "a".repeat(64)
            + "@"
            + "İ".repeat(20)
            + "."
            + "İ".repeat(20)
            + "."
            + "b".repeat(60)
            + "."
            + "c".repeat(60)
            + ".example.com";

    json(post("/users"), adminAuth(), createBody("Ana", email, "S3cretPass", "CLIENT"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors", hasSize(1)))
        .andExpect(jsonPath("$.errors[0].field").value("email"))
        .andExpect(jsonPath("$.errors[0].message").value(containsString("254")));
  }

  @Test
  void nonAsciiPasswordsAreAcceptedUpTo72Bytes() throws Exception {
    String longest = "ñ".repeat(36);

    json(post("/users"), adminAuth(), createBody("Ana", "utf8@example.com", longest, "CLIENT"))
        .andExpect(status().isCreated());
    login("utf8@example.com", longest).andExpect(status().isOk());
  }

  @Test
  void nonAsciiPasswordOver72BytesIsRejectedAsAValidationError() throws Exception {
    String tooLong = "ñ".repeat(37);

    json(post("/users"), adminAuth(), createBody("Ana", "utf8long@example.com", tooLong, "CLIENT"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors", hasSize(1)))
        .andExpect(jsonPath("$.errors[0].field").value("password"))
        .andExpect(jsonPath("$.errors[0].message").value(containsString("72 bytes")));

    assertThat(userRepository.existsByEmail("utf8long@example.com")).isFalse();
  }

  @Test
  void theByteLimitMessageIsTranslatedToSpanish() throws Exception {
    mockMvc
        .perform(
            post("/users")
                .header("Authorization", adminAuth())
                .header("Accept-Language", "es")
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody("Ana", "utf8es@example.com", "ñ".repeat(37), "CLIENT")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].field").value("password"))
        .andExpect(jsonPath("$.errors[0].message").value(containsString("72 bytes")))
        .andExpect(jsonPath("$.errors[0].message").value(containsString("no debe")));
  }

  @Test
  void passwordsAreAcceptedUpTo72Characters() throws Exception {
    String longest = "p".repeat(72);

    json(post("/users"), adminAuth(), createBody("Ana", "long@example.com", longest, "CLIENT"))
        .andExpect(status().isCreated());
    login("long@example.com", longest).andExpect(status().isOk());

    json(
            post("/users"),
            adminAuth(),
            createBody("Ana", "toolong@example.com", longest + "p", "CLIENT"))
        .andExpect(status().isBadRequest());
  }

  // ---- Admin lists users ----

  @Test
  void filterActiveAgents() throws Exception {
    users.create("agent1@example.com", Role.AGENT);
    users.create("agent2@example.com", Role.AGENT);
    users.create("agent3@example.com", Role.AGENT, false);
    users.create("client1@example.com", Role.CLIENT);

    mockMvc
        .perform(
            get("/users")
                .header("Authorization", adminAuth())
                .param("role", "AGENT")
                .param("active", "true"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content", hasSize(2)))
        .andExpect(
            jsonPath(
                "$.content[*].email",
                containsInAnyOrder("agent1@example.com", "agent2@example.com")))
        .andExpect(jsonPath("$.totalElements").value(2))
        .andExpect(jsonPath("$.page").value(0))
        .andExpect(jsonPath("$.size").value(20))
        .andExpect(jsonPath("$.totalPages").value(1));
  }

  @Test
  void listIsNewestFirstAndPaged() throws Exception {
    users.create("p1@example.com", Role.CLIENT);
    users.create("p2@example.com", Role.CLIENT);
    users.create("p3@example.com", Role.CLIENT);

    mockMvc
        .perform(
            get("/users")
                .header("Authorization", adminAuth())
                .param("role", "CLIENT")
                .param("size", "2"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].email").value("p3@example.com"))
        .andExpect(jsonPath("$.content[1].email").value("p2@example.com"))
        .andExpect(jsonPath("$.totalElements").value(3))
        .andExpect(jsonPath("$.totalPages").value(2));

    mockMvc
        .perform(
            get("/users")
                .header("Authorization", adminAuth())
                .param("role", "CLIENT")
                .param("size", "2")
                .param("page", "1"))
        .andExpect(jsonPath("$.content[0].email").value("p1@example.com"))
        .andExpect(jsonPath("$.content", hasSize(1)));
  }

  @Test
  void pageSizeIsCappedAt100() throws Exception {
    mockMvc
        .perform(get("/users").header("Authorization", adminAuth()).param("size", "500"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.size").value(100));
  }

  @Test
  void nonAdminCannotListUsers() throws Exception {
    users.create("agent-lister@example.com", Role.AGENT);

    mockMvc
        .perform(
            get("/users")
                .header("Authorization", bearer("agent-lister@example.com", TestUsers.PASSWORD)))
        .andExpect(status().isForbidden());
  }

  // ---- Admin views a user / current user ----

  @Test
  void unknownUserIsNotFound() throws Exception {
    mockMvc
        .perform(get("/users/999999").header("Authorization", adminAuth()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
  }

  @Test
  void clientReadsItsOwnProfile() throws Exception {
    users.create("client@example.com", Role.CLIENT);

    mockMvc
        .perform(
            get("/users/me")
                .header("Authorization", bearer("client@example.com", TestUsers.PASSWORD)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value("client@example.com"))
        .andExpect(jsonPath("$.role").value("CLIENT"));
  }

  // ---- Activate and deactivate ----

  @Test
  void adminDeactivatesAnAgentWhoCanNoLongerLogIn() throws Exception {
    User agent = users.create("deact@example.com", Role.AGENT);

    json(patch("/users/" + agent.getId()), adminAuth(), "{\"active\": false}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(false));

    login("deact@example.com", TestUsers.PASSWORD)
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("AUTH_INVALID_CREDENTIALS"));
    assertThat(userRepository.findById(agent.getId()).orElseThrow().isActive()).isFalse();
  }

  @Test
  void adminReactivatesAClientWhoCanLogInAgain() throws Exception {
    User client = users.create("react@example.com", Role.CLIENT, false);

    json(patch("/users/" + client.getId()), adminAuth(), "{\"active\": true}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(true));

    login("react@example.com", TestUsers.PASSWORD).andExpect(status().isOk());
  }

  @Test
  void repeatingTheCurrentStatusSucceeds() throws Exception {
    User client = users.create("same@example.com", Role.CLIENT);

    json(patch("/users/" + client.getId()), adminAuth(), "{\"active\": true}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(true));
  }

  @Test
  void missingActiveFieldIsRejected() throws Exception {
    User client = users.create("missing@example.com", Role.CLIENT);

    json(patch("/users/" + client.getId()), adminAuth(), "{}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[?(@.field=='active')]").exists());
  }

  @Test
  void statusChangeOfAnUnknownUserIsNotFound() throws Exception {
    json(patch("/users/999999"), adminAuth(), "{\"active\": false}")
        .andExpect(status().isNotFound());
  }

  @Test
  void adminCannotDeactivateThemselves() throws Exception {
    json(patch("/users/" + admin.getId()), adminAuth(), "{\"active\": false}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("USER_SELF_DEACTIVATION"));

    assertThat(userRepository.findById(admin.getId()).orElseThrow().isActive()).isTrue();
  }

  @Test
  void noEndpointDeletesUsers() throws Exception {
    User client = users.create("keep@example.com", Role.CLIENT);

    mockMvc
        .perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                    "/users/" + client.getId())
                .header("Authorization", adminAuth()))
        .andExpect(status().isMethodNotAllowed());

    assertThat(userRepository.existsById(client.getId())).isTrue();
  }
}
