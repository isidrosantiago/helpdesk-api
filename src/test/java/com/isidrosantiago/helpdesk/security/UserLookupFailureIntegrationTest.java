package com.isidrosantiago.helpdesk.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import com.isidrosantiago.helpdesk.TestSettings;
import com.isidrosantiago.helpdesk.TestTokens;
import com.isidrosantiago.helpdesk.TestcontainersConfiguration;
import com.isidrosantiago.helpdesk.managers.UserManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Runs against a real servlet container, because the bug only shows once the container dispatches
 * an exception to {@code /error}, which MockMvc never does.
 */
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "helpdesk.security.jwt.secret=" + TestSettings.JWT_SECRET,
      "helpdesk.bootstrap.admin.email=" + TestSettings.ADMIN_EMAIL,
      "helpdesk.bootstrap.admin.password=" + TestSettings.ADMIN_PASSWORD,
      "helpdesk.bootstrap.admin.name=" + TestSettings.ADMIN_NAME,
      "helpdesk.security.cors.allowed-origins=" + TestSettings.ALLOWED_ORIGIN
    })
class UserLookupFailureIntegrationTest {

  @LocalServerPort private int port;
  @Autowired private JwtEncoder jwtEncoder;
  @MockitoSpyBean private UserManager userManager;

  private HttpResponse<String> getMe(String token, String language) throws Exception {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/users/me"))
            .header("Authorization", "Bearer " + token)
            .GET();
    if (language != null) {
      request.header("Accept-Language", language);
    }
    return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private String validToken() {
    return TestTokens.signed(jwtEncoder, 1L, "ADMIN", Instant.now(), Duration.ofHours(1));
  }

  @Test
  void aDatabaseFailureDuringTheUserLookupIsAServerErrorNotAnInvalidToken(CapturedOutput output)
      throws Exception {
    doThrow(new DataAccessResourceFailureException("connection refused"))
        .when(userManager)
        .findAuthStatus(any());
    String token = validToken();

    HttpResponse<String> response = getMe(token, null);

    assertThat(response.statusCode()).isEqualTo(500);
    assertThat(response.headers().firstValue("Content-Type").orElse(""))
        .startsWith("application/problem+json");
    assertThat(response.headers().firstValue("WWW-Authenticate")).isEmpty();
    assertThat(response.body())
        .contains("\"code\":\"INTERNAL_ERROR\"")
        .contains("\"status\":500")
        .doesNotContain("connection refused");
    assertThat(output.getAll()).doesNotContain(token);
  }

  @Test
  void theServerErrorIsLocalized() throws Exception {
    doThrow(new DataAccessResourceFailureException("connection refused"))
        .when(userManager)
        .findAuthStatus(any());

    HttpResponse<String> response = getMe(validToken(), "es");

    assertThat(response.statusCode()).isEqualTo(500);
    assertThat(response.body())
        .contains("Ocurrió un error inesperado. Inténtalo de nuevo más tarde.");
  }

  @Test
  void aBadTokenIsStillUnauthenticated() throws Exception {
    HttpResponse<String> response = getMe("not.a.jwt", null);

    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(response.body()).contains("\"code\":\"AUTH_UNAUTHENTICATED\"");
  }
}
