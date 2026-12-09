package com.isidrosantiago.helpdesk.security;

import com.isidrosantiago.helpdesk.config.CorsProperties;
import com.isidrosantiago.helpdesk.managers.UserManager;
import java.time.Duration;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

/**
 * Stateless JWT security: tokens come from the Bearer header or the auth cookie, CSRF is handled by
 * {@code SameSite=Lax} plus {@link OriginVerificationFilter}, and only login and logout are public.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

  private static final RequestMatcher PUBLIC_AUTH_ENDPOINTS =
      new OrRequestMatcher(
          PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/auth/login"),
          PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/auth/logout"));

  /**
   * Reads the token from the header or the cookie, except on login and logout. Those endpoints are
   * public, so a stale or expired token must not stop a user from logging in again or out.
   */
  private static BearerTokenResolver bearerTokenResolver() {
    BearerTokenResolver delegate = new HeaderThenCookieBearerTokenResolver();
    return request -> PUBLIC_AUTH_ENDPOINTS.matches(request) ? null : delegate.resolve(request);
  }

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      UserManager userManager,
      CorsProperties corsProperties,
      ProblemResponseWriter problemWriter,
      ProblemAuthenticationEntryPoint entryPoint,
      ProblemAccessDeniedHandler accessDeniedHandler)
      throws Exception {
    http.csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .httpBasic(AbstractHttpConfigurer::disable)
        .formLogin(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .requestCache(AbstractHttpConfigurer::disable)
        .cors(Customizer.withDefaults())
        .addFilterBefore(
            new OriginVerificationFilter(corsProperties, problemWriter), CorsFilter.class)
        .authorizeHttpRequests(
            auth ->
                auth.requestMatchers(PUBLIC_AUTH_ENDPOINTS)
                    .permitAll()
                    .anyRequest()
                    .authenticated())
        .exceptionHandling(
            e -> e.authenticationEntryPoint(entryPoint).accessDeniedHandler(accessDeniedHandler))
        .oauth2ResourceServer(
            oauth ->
                oauth
                    .bearerTokenResolver(bearerTokenResolver())
                    .authenticationEntryPoint(entryPoint)
                    .accessDeniedHandler(accessDeniedHandler)
                    .jwt(
                        jwt ->
                            jwt.jwtAuthenticationConverter(
                                new ActiveUserJwtAuthenticationConverter(userManager))));
    return http.build();
  }

  /** Exact origins only (no wildcards), because credentials are allowed. */
  @Bean
  CorsConfigurationSource corsConfigurationSource(CorsProperties properties) {
    CorsConfiguration configuration = new CorsConfiguration();
    configuration.setAllowedOrigins(OriginNormalizer.normalizeAll(properties.getAllowedOrigins()));
    configuration.setAllowCredentials(true);
    configuration.setAllowedMethods(List.of("GET", "POST", "PATCH", "PUT", "DELETE", "OPTIONS"));
    configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept-Language"));
    configuration.setExposedHeaders(List.of("Location"));
    configuration.setMaxAge(Duration.ofHours(1));
    UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/**", configuration);
    return source;
  }
}
