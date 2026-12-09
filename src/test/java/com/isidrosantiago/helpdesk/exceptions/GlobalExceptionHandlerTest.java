package com.isidrosantiago.helpdesk.exceptions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.isidrosantiago.helpdesk.config.ClockConfig;
import com.isidrosantiago.helpdesk.config.LocaleConfig;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@WebMvcTest(GlobalExceptionHandlerTest.ThrowawayController.class)
@Import({
  GlobalExceptionHandler.class,
  ProblemDetailFactory.class,
  LocaleConfig.class,
  ClockConfig.class,
  GlobalExceptionHandlerTest.MethodSecurityConfig.class,
  GlobalExceptionHandlerTest.ThrowawayController.class
})
@ExtendWith(OutputCaptureExtension.class)
@WithMockUser(roles = "CLIENT")
class GlobalExceptionHandlerTest {

  @Autowired private MockMvc mockMvc;

  @TestConfiguration
  @EnableMethodSecurity
  static class MethodSecurityConfig {}

  enum Color {
    RED
  }

  record Body(
      @NotBlank(message = "{validation.required}") String name,
      @Email(message = "{validation.email}") String email,
      Color color) {}

  @RestController
  static class ThrowawayController {

    @GetMapping("/test/domain")
    String domain() {
      throw new DomainException(ErrorCode.USER_NOT_FOUND, 1L);
    }

    @PostMapping("/test/validate")
    String validate(@Valid @RequestBody Body body) {
      return "ok";
    }

    @GetMapping("/test/items/{id}")
    String item(@PathVariable Long id) {
      return "ok";
    }

    @GetMapping("/test/admin")
    @PreAuthorize("hasRole('ADMIN')")
    String admin() {
      return "ok";
    }

    @GetMapping("/test/boom")
    String boom() {
      throw new IllegalStateException("boom secret detail");
    }

    @GetMapping("/test/bean")
    Map<String, String> bean() {
      return Map.of("name", "value");
    }

    @GetMapping(value = "/test/json-only", produces = MediaType.APPLICATION_JSON_VALUE)
    Map<String, String> jsonOnly() {
      return Map.of("name", "value");
    }

    @GetMapping("/test/needs-header")
    String needsHeader(@RequestHeader("X-Needed") String needed) {
      return needed;
    }

    @GetMapping("/test/status-exception")
    String statusException() {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "secret reason");
    }

    @GetMapping("/test/server-error-response")
    String serverErrorResponse() {
      throw new ErrorResponseException(HttpStatus.SERVICE_UNAVAILABLE);
    }
  }

  @Test
  void domainExceptionBecomesALocalizedProblem() throws Exception {
    mockMvc
        .perform(get("/test/domain"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"))
        .andExpect(jsonPath("$.message").value("User not found."))
        .andExpect(jsonPath("$.timestamp").exists());

    mockMvc
        .perform(get("/test/domain").header("Accept-Language", "es"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.message").value("Usuario no encontrado."));
  }

  @Test
  void invalidBodyListsEachInvalidFieldInTheRequestLanguage() throws Exception {
    String body = "{\"name\": \" \", \"email\": \"not-an-email\"}";

    mockMvc
        .perform(
            post("/test/validate")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[?(@.field=='name')].message").value("must not be blank"))
        .andExpect(
            jsonPath("$.errors[?(@.field=='email')].message")
                .value("must be a valid email address"));

    mockMvc
        .perform(
            post("/test/validate")
                .with(csrf())
                .header("Accept-Language", "es")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("La solicitud contiene campos inválidos."))
        .andExpect(jsonPath("$.errors[?(@.field=='name')].message").value("no debe estar vacío"));
  }

  @Test
  void unreadableJsonIsMalformedRequest() throws Exception {
    mockMvc
        .perform(
            post("/test/validate")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{not json"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  @Test
  void unknownEnumValueIsAValidationFailureNamingTheField() throws Exception {
    String body = "{\"name\": \"Ana\", \"color\": \"PURPLE\"}";

    mockMvc
        .perform(
            post("/test/validate")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[?(@.field=='color')].message").value("is not a valid value"));

    mockMvc
        .perform(
            post("/test/validate")
                .with(csrf())
                .header("Accept-Language", "es")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(
            jsonPath("$.errors[?(@.field=='color')].message").value("no es un valor válido"));
  }

  @Test
  void parameterTypeMismatchIsMalformedRequest() throws Exception {
    mockMvc
        .perform(get("/test/items/abc"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  @Test
  void accessDeniedFromPreAuthorizeIsForbiddenInBothLanguages() throws Exception {
    mockMvc
        .perform(get("/test/admin"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("AUTH_FORBIDDEN"))
        .andExpect(
            jsonPath("$.message").value("You do not have permission to perform this action."));

    mockMvc
        .perform(get("/test/admin").header("Accept-Language", "es"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.message").value("No tienes permiso para realizar esta acción."));
  }

  @Test
  void unknownPathIsResourceNotFound() throws Exception {
    mockMvc
        .perform(get("/test/does-not-exist"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
  }

  @Test
  void unsupportedMethodIsMethodNotAllowed() throws Exception {
    mockMvc
        .perform(post("/test/domain").with(csrf()))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
  }

  @Test
  void unsupportedContentTypeIsUnsupportedMediaType() throws Exception {
    mockMvc
        .perform(post("/test/validate").with(csrf()).contentType(MediaType.TEXT_PLAIN).content("x"))
        .andExpect(status().isUnsupportedMediaType())
        .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
  }

  @Test
  void notAcceptableIsAClientErrorWithItsOwnStatusAndNoErrorLog(CapturedOutput output)
      throws Exception {
    mockMvc
        .perform(get("/test/bean").accept(MediaType.APPLICATION_XML))
        .andExpect(status().isNotAcceptable())
        .andExpect(jsonPath("$.status").value(406))
        .andExpect(jsonPath("$.code").value("REQUEST_REJECTED"))
        .andExpect(jsonPath("$.message").value("The request cannot be processed as sent."));

    mockMvc
        .perform(
            get("/test/json-only")
                .accept(MediaType.APPLICATION_XML)
                .header("Accept-Language", "es"))
        .andExpect(status().isNotAcceptable())
        .andExpect(jsonPath("$.code").value("REQUEST_REJECTED"))
        .andExpect(
            jsonPath("$.message").value("La solicitud no se puede procesar tal como se envió."));

    assertThat(output.getAll()).doesNotContain(" ERROR ");
  }

  @Test
  void aMissingRequestHeaderIsABadRequestNotAnInternalError() throws Exception {
    mockMvc
        .perform(get("/test/needs-header"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("REQUEST_REJECTED"));
  }

  @Test
  void aClientErrorStatusExceptionKeepsItsStatusButNotItsReason() throws Exception {
    mockMvc
        .perform(get("/test/status-exception"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.status").value(409))
        .andExpect(jsonPath("$.code").value("REQUEST_REJECTED"))
        .andExpect(content().string(not(containsString("secret reason"))));
  }

  @Test
  void aServerErrorResponseStaysAGenericInternalError() throws Exception {
    mockMvc
        .perform(get("/test/server-error-response"))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
  }

  @Test
  void unexpectedExceptionIsAGenericInternalErrorWithoutDetails() throws Exception {
    mockMvc
        .perform(get("/test/boom"))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(
            jsonPath("$.message").value("An unexpected error occurred. Please try again later."))
        .andExpect(content().string(not(containsString("IllegalStateException"))))
        .andExpect(content().string(not(containsString("boom secret detail"))))
        .andExpect(content().string(not(containsString("at com.isidrosantiago"))));

    mockMvc
        .perform(get("/test/boom").header("Accept-Language", "es"))
        .andExpect(status().isInternalServerError())
        .andExpect(
            jsonPath("$.message")
                .value("Ocurrió un error inesperado. Inténtalo de nuevo más tarde."));
  }
}
