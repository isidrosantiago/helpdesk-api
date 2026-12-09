package com.isidrosantiago.helpdesk.config;

import com.isidrosantiago.helpdesk.constants.AppConstants;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** Signs and verifies access tokens with one shared HMAC secret (HS256). */
@Configuration(proxyBeanMethods = false)
public class JwtConfig {

  private static final String HMAC_ALGORITHM = "HmacSHA256";

  private static SecretKey key(JwtProperties properties) {
    return new SecretKeySpec(
        properties.getSecret().getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM);
  }

  @Bean
  public JwtEncoder jwtEncoder(JwtProperties properties) {
    return new NimbusJwtEncoder(new ImmutableSecret<>(key(properties)));
  }

  @Bean
  public JwtDecoder jwtDecoder(JwtProperties properties, Clock clock) {
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withSecretKey(key(properties)).macAlgorithm(MacAlgorithm.HS256).build();
    // Signature is verified by Nimbus; here we add the expiry and issuer checks. The expiry check
    // has no clock skew (Spring's default allows 60 s), so an expired token is rejected at once.
    JwtTimestampValidator timestamps = new JwtTimestampValidator(AppConstants.Jwt.CLOCK_SKEW);
    timestamps.setClock(clock);
    OAuth2TokenValidator<Jwt> validator =
        new DelegatingOAuth2TokenValidator<>(
            timestamps, new JwtIssuerValidator(properties.getIssuer()));
    decoder.setJwtValidator(validator);
    return decoder;
  }
}
