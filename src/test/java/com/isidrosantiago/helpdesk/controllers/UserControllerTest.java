package com.isidrosantiago.helpdesk.controllers;

import static org.hamcrest.Matchers.endsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.isidrosantiago.helpdesk.ControllerTest;
import com.isidrosantiago.helpdesk.dtos.CreateUserRequest;
import com.isidrosantiago.helpdesk.dtos.PageResponse;
import com.isidrosantiago.helpdesk.dtos.UserResponse;
import com.isidrosantiago.helpdesk.entities.Role;
import com.isidrosantiago.helpdesk.exceptions.DomainException;
import com.isidrosantiago.helpdesk.exceptions.ErrorCode;
import com.isidrosantiago.helpdesk.managers.UserManager;
import com.isidrosantiago.helpdesk.security.AuthenticatedUser;
import com.isidrosantiago.helpdesk.services.UserService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@ControllerTest(UserController.class)
class UserControllerTest {

  private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

  @Autowired private MockMvc mockMvc;
  @MockitoBean private UserService userService;
  @MockitoBean private UserManager userManager;

  private static AuthenticatedUser principal(Role role) {
    return new AuthenticatedUser(1L, role.name().toLowerCase() + "@example.com", role);
  }

  private static RequestPostProcessor as(Role role) {
    return authentication(
        UsernamePasswordAuthenticationToken.authenticated(
            principal(role), null, List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
  }

  private static UserResponse response(Long id, Role role, boolean active) {
    return new UserResponse(id, "Name", "user" + id + "@example.com", role, active, NOW, NOW);
  }

  private static final String VALID_CREATE =
      "{\"name\": \"Ana\", \"email\": \"ana@example.com\", \"password\": \"S3cretPass\","
          + " \"role\": \"AGENT\"}";

  // ---- POST /users ----

  @Test
  void adminCreatesAUserAndGetsLocation() throws Exception {
    when(userService.create(
            new CreateUserRequest("Ana", "ana@example.com", "S3cretPass", Role.AGENT)))
        .thenReturn(response(3L, Role.AGENT, true));

    mockMvc
        .perform(
            post("/users")
                .with(as(Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_CREATE))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", endsWith("/users/3")))
        .andExpect(jsonPath("$.id").value(3))
        .andExpect(jsonPath("$.role").value("AGENT"))
        .andExpect(jsonPath("$.active").value(true))
        .andExpect(jsonPath("$.password").doesNotExist())
        .andExpect(jsonPath("$.passwordHash").doesNotExist());
  }

  @ParameterizedTest
  @EnumSource(
      value = Role.class,
      names = {"AGENT", "CLIENT"})
  void nonAdminCannotCreateUsers(Role role) throws Exception {
    mockMvc
        .perform(
            post("/users")
                .with(as(role))
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_CREATE))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("AUTH_FORBIDDEN"));

    verifyNoInteractions(userService);
  }

  @Test
  void createRequiresAuthentication() throws Exception {
    mockMvc
        .perform(post("/users").contentType(MediaType.APPLICATION_JSON).content(VALID_CREATE))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("AUTH_UNAUTHENTICATED"));
  }

  @Test
  void anEmailWithSurroundingWhitespaceIsTrimmedNotRejected() throws Exception {
    when(userService.create(
            new CreateUserRequest("Ana", "ana@example.com", "S3cretPass", Role.AGENT)))
        .thenReturn(response(3L, Role.AGENT, true));

    mockMvc
        .perform(
            post("/users")
                .with(as(Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_CREATE.replace("ana@example.com", "  ana@example.com ")))
        .andExpect(status().isCreated());
  }

  @Test
  void invalidCreateBodyListsEachInvalidField() throws Exception {
    String body = "{\"name\": \" \", \"email\": \"not-an-email\", \"password\": \"1234567\"}";

    mockMvc
        .perform(
            post("/users")
                .with(as(Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[?(@.field=='name')]").exists())
        .andExpect(jsonPath("$.errors[?(@.field=='email')]").exists())
        .andExpect(
            jsonPath("$.errors[?(@.field=='password')].message")
                .value("must have at least 8 characters"))
        .andExpect(jsonPath("$.errors[?(@.field=='role')]").exists());

    verify(userService, never()).create(any());
  }

  @Test
  void aWhitespaceOnlyPasswordIsRejectedBecauseItCouldNeverBeUsedToLogIn() throws Exception {
    String body =
        "{\"name\": \"Ana\", \"email\": \"ana@example.com\", \"password\": \"          \","
            + " \"role\": \"AGENT\"}";

    mockMvc
        .perform(
            post("/users")
                .with(as(Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors.length()").value(1))
        .andExpect(jsonPath("$.errors[0].field").value("password"));

    verify(userService, never()).create(any());
  }

  @Test
  void aPasswordOver72BytesIsRejectedEvenWhenItHasFewerThan72Characters() throws Exception {
    String body =
        "{\"name\": \"Ana\", \"email\": \"ana@example.com\", \"password\": \""
            + "ñ".repeat(37)
            + "\", \"role\": \"AGENT\"}";

    mockMvc
        .perform(
            post("/users")
                .with(as(Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors.length()").value(1))
        .andExpect(jsonPath("$.errors[0].field").value("password"))
        .andExpect(
            jsonPath("$.errors[0].message").value("must not be longer than 72 bytes (UTF-8)"));

    verify(userService, never()).create(any());
  }

  @Test
  void validationMessagesAreLocalized() throws Exception {
    mockMvc
        .perform(
            post("/users")
                .with(as(Role.ADMIN))
                .header("Accept-Language", "es")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\": \"Ana\", \"email\": \"ana@example.com\", \"password\": \"1\", \"role\": \"AGENT\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(
            jsonPath("$.errors[?(@.field=='password')].message")
                .value("debe tener al menos 8 caracteres"));
  }

  @Test
  void tooLongFieldsAreRejected() throws Exception {
    String body =
        "{\"name\": \""
            + "n".repeat(101)
            + "\", \"email\": \""
            + "e".repeat(250)
            + "@x.com\","
            + " \"password\": \""
            + "p".repeat(73)
            + "\", \"role\": \"AGENT\"}";

    mockMvc
        .perform(
            post("/users")
                .with(as(Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[?(@.field=='name')]").exists())
        .andExpect(jsonPath("$.errors[?(@.field=='email')]").exists())
        .andExpect(jsonPath("$.errors[?(@.field=='password')]").exists());
  }

  @Test
  void unknownRoleIsAValidationFailureOnTheRoleField() throws Exception {
    String body =
        "{\"name\": \"Ana\", \"email\": \"ana@example.com\", \"password\": \"S3cretPass\","
            + " \"role\": \"SUPERHERO\"}";

    mockMvc
        .perform(
            post("/users")
                .with(as(Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[?(@.field=='role')]").exists());
  }

  @Test
  void domainErrorsFromTheServiceKeepTheirStatus() throws Exception {
    when(userService.create(any())).thenThrow(new DomainException(ErrorCode.USER_EMAIL_TAKEN));

    mockMvc
        .perform(
            post("/users")
                .with(as(Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_CREATE))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("USER_EMAIL_TAKEN"));
  }

  // ---- GET /users ----

  @Test
  void adminListsUsersWithFiltersAndPaging() throws Exception {
    when(userService.list(Role.AGENT, true, 1, 5))
        .thenReturn(new PageResponse<>(List.of(response(2L, Role.AGENT, true)), 1, 5, 6, 2));

    mockMvc
        .perform(
            get("/users")
                .with(as(Role.ADMIN))
                .param("role", "AGENT")
                .param("active", "true")
                .param("page", "1")
                .param("size", "5"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].id").value(2))
        .andExpect(jsonPath("$.page").value(1))
        .andExpect(jsonPath("$.size").value(5))
        .andExpect(jsonPath("$.totalElements").value(6))
        .andExpect(jsonPath("$.totalPages").value(2));
  }

  @Test
  void listWithoutParametersPassesNulls() throws Exception {
    when(userService.list(null, null, null, null))
        .thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

    mockMvc.perform(get("/users").with(as(Role.ADMIN))).andExpect(status().isOk());
  }

  @ParameterizedTest
  @EnumSource(
      value = Role.class,
      names = {"AGENT", "CLIENT"})
  void nonAdminCannotListUsers(Role role) throws Exception {
    mockMvc
        .perform(get("/users").with(as(role)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("AUTH_FORBIDDEN"));
  }

  @Test
  void listRejectsAnUnknownRoleFilter() throws Exception {
    mockMvc
        .perform(get("/users").with(as(Role.ADMIN)).param("role", "SUPERHERO"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  // ---- GET /users/{id} ----

  @Test
  void adminViewsAUser() throws Exception {
    when(userService.get(5L)).thenReturn(response(5L, Role.CLIENT, false));

    mockMvc
        .perform(get("/users/5").with(as(Role.ADMIN)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(5))
        .andExpect(jsonPath("$.name").exists())
        .andExpect(jsonPath("$.email").exists())
        .andExpect(jsonPath("$.role").value("CLIENT"))
        .andExpect(jsonPath("$.active").value(false))
        .andExpect(jsonPath("$.createdAt").exists())
        .andExpect(jsonPath("$.updatedAt").exists())
        .andExpect(jsonPath("$.password").doesNotExist());
  }

  @Test
  void unknownUserIsNotFound() throws Exception {
    when(userService.get(999999L)).thenThrow(new DomainException(ErrorCode.USER_NOT_FOUND));

    mockMvc
        .perform(get("/users/999999").with(as(Role.ADMIN)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
  }

  @Test
  void nonAdminCannotViewAnotherUser() throws Exception {
    mockMvc.perform(get("/users/5").with(as(Role.AGENT))).andExpect(status().isForbidden());
  }

  @Test
  void aNonNumericIdIsNotAnEndpoint() throws Exception {
    mockMvc
        .perform(get("/users/abc").with(as(Role.ADMIN)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
  }

  // ---- GET /users/me ----

  @ParameterizedTest
  @EnumSource(Role.class)
  void everyRoleReadsItsOwnProfile(Role role) throws Exception {
    when(userService.me(principal(role))).thenReturn(response(1L, role, true));

    mockMvc
        .perform(get("/users/me").with(as(role)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.role").value(role.name()));
  }

  @Test
  void meRequiresAuthentication() throws Exception {
    mockMvc.perform(get("/users/me")).andExpect(status().isUnauthorized());
  }

  // ---- PATCH /users/{id} ----

  @Test
  void adminChangesAUsersStatus() throws Exception {
    when(userService.updateStatus(1L, 7L, false)).thenReturn(response(7L, Role.AGENT, false));

    mockMvc
        .perform(
            patch("/users/7")
                .with(as(Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\": false}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(false));
  }

  @Test
  void missingActiveFieldIsAValidationFailure() throws Exception {
    mockMvc
        .perform(
            patch("/users/7")
                .with(as(Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[?(@.field=='active')]").exists());
  }

  @Test
  void statusChangeOfAnUnknownUserIsNotFound() throws Exception {
    when(userService.updateStatus(1L, 999999L, false))
        .thenThrow(new DomainException(ErrorCode.USER_NOT_FOUND));

    mockMvc
        .perform(
            patch("/users/999999")
                .with(as(Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\": false}"))
        .andExpect(status().isNotFound());
  }

  @Test
  void selfDeactivationIsAConflict() throws Exception {
    when(userService.updateStatus(1L, 1L, false))
        .thenThrow(new DomainException(ErrorCode.USER_SELF_DEACTIVATION));

    mockMvc
        .perform(
            patch("/users/1")
                .with(as(Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\": false}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("USER_SELF_DEACTIVATION"));
  }

  @Test
  void nonAdminCannotChangeStatus() throws Exception {
    mockMvc
        .perform(
            patch("/users/7")
                .with(as(Role.AGENT))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\": false}"))
        .andExpect(status().isForbidden());

    verifyNoInteractions(userService);
  }
}
