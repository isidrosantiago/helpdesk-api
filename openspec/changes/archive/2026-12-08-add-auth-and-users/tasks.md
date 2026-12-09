# Tasks

Every implementation task follows strict TDD: write the failing test first, make it pass with the smallest change, then refactor. "Verify" names the test or command that proves the task is done. Integration tests use `TestcontainersConfiguration` (Docker must be running).

## 1. Setup

- [x] 1.1 Add `spring-boot-starter-security-oauth2-resource-server` to `pom.xml` (and its `-test` starter if Boot 4.2 provides one) and verify `./mvnw -q dependency:tree` lists `spring-security-oauth2-jose` and `./mvnw compile` succeeds.
- [x] 1.2 Create the package skeleton under `com.isidrosantiago.helpdesk` (`controllers`, `services`, `managers`, `repositories`, `entities`, `dtos`, `security`, `config`, `exceptions`, `events`, `constants`) and `AppConstants` with the issuer, claim names, pagination limits and field length constants from design D1, D5 and D10; verify `./mvnw compile` succeeds.
- [x] 1.3 Add a shared integration-test setup that supplies test values for `helpdesk.security.jwt.secret` and the bootstrap admin settings (not a `src/test/resources/application.properties`), apply it to `HelpdeskApiApplicationTests`, and verify `contextLoads` passes (later groups reuse this setup when they make the settings required).

## 2. Error handling and i18n foundation

- [x] 2.1 Write `MessageSource` tests that load `error.*` and `validation.*` keys in `en` and `es` and fail on any key missing from either bundle; add `messages.properties`, `messages_en.properties`, `messages_es.properties`, `spring.messages.*` settings and `LocaleConfig` (`en`/`es`, default `en`); verify the bundle tests pass.
- [x] 2.2 Write unit tests for `ErrorCode` (status, message key, client-safe flag for every code in design D6) and `DomainException`; implement both; verify the tests pass.
- [x] 2.3 Write unit tests for `ProblemDetailFactory` (localized `message`/`detail`, `code`, `status`, `timestamp`, `instance`, optional `errors`, generic message when the code is not client-safe); implement it; verify the tests pass.
- [x] 2.4 Write `@WebMvcTest` tests with a throwaway test controller covering `DomainException`, `MethodArgumentNotValidException` (field list), unreadable JSON, type mismatch, `AuthorizationDeniedException` (403) and an unexpected `RuntimeException` (500, no stack trace or class name in body), in `en` and `es`; implement `GlobalExceptionHandler`; verify the tests pass.

## 3. User model and persistence

- [x] 3.1 Write a `@DataJpaTest` (Testcontainers) for `User`/`Role` that saves a user and checks generated id, timestamps, default `active = true`, the `users` table name and the unique email constraint; implement the entity per design D5; verify the test passes.
- [x] 3.2 Extend the repository test for `existsByEmail`, `findByEmail`, `existsByRole`, the auth-status projection by id, and the role/active filtered page query sorted `createdAt DESC, id DESC`; implement `UserRepository`; verify the tests pass.
- [x] 3.3 Add the `PasswordEncoder` bean (BCrypt) with a unit test showing a hash differs from the raw password and `matches` succeeds; verify the test passes.

## 4. User rules (UserManager)

- [x] 4.1 Write `UserManager` unit tests for email normalization and `create`: lower-cased trimmed email, hashed password, active by default, `USER_ROLE_NOT_ALLOWED` for `ADMIN`, `USER_EMAIL_TAKEN` for an existing email (any case, active or not) and for a `DataIntegrityViolationException` race; implement; verify the tests pass.
- [x] 4.2 Write `UserManager` unit tests for `authenticate`: success, unknown email (still runs one BCrypt comparison against the dummy hash), wrong password and inactive user all raising `AUTH_INVALID_CREDENTIALS`; implement; verify the tests pass.
- [x] 4.3 Write `UserManager` unit tests for `updateStatus`: deactivate, reactivate, idempotent repeat with no event, `USER_NOT_FOUND`, `USER_SELF_DEACTIVATION`, and `UserDeactivatedEvent` published only on an active-to-inactive transition; add `UserDeactivatedEvent` and implement; verify the tests pass.
- [x] 4.4 Write `UserManager` unit tests for `findById` (`USER_NOT_FOUND`), the filtered page lookup, and the auth-status lookup used per request; implement; verify the tests pass.

## 5. Admin bootstrap

- [x] 5.1 Add `AdminBootstrapProperties` (`helpdesk.bootstrap.admin.*` bound from `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `ADMIN_NAME`) and the `application.properties` entries from design D11; verify `./mvnw compile` succeeds.
- [x] 5.2 Write `AdminBootstrapManager` unit tests: skip when any ADMIN exists (settings may be absent, existing admin untouched), create an active ADMIN with a hashed password when none exists, fail with a clear message when email or password is missing or invalid, fail when the email belongs to a non-admin, and never log the password; implement it and its `ApplicationRunner`; verify the tests pass.
- [x] 5.3 Write an integration test that starts the context against an empty database with test admin settings and asserts the seeded ADMIN exists and its password matches; verify it passes.

## 6. Tokens and security chain

- [x] 6.1 Add `JwtProperties` (`@Validated`: secret required and at least 32 bytes, expiration `Duration` default `1h`, issuer) with a binding test that rejects a short or missing secret; verify the test passes.
- [x] 6.2 Write `TokenManager` unit tests: issued token decodes with the configured `JwtDecoder`, has `sub` = user id, `role`, `iss`, `iat`, and `exp` = now + lifetime; `expiresIn` matches the configured lifetime (for example 30m gives 1800); implement `JwtConfig` (`NimbusJwtEncoder`/`NimbusJwtDecoder`, HS256, issuer validator) and `TokenManager`; verify the tests pass.
- [x] 6.3 Write unit tests for `ActiveUserJwtAuthenticationConverter`: active user gives an `AuthenticatedUser` principal with `ROLE_<db role>`; missing or inactive user throws `InvalidBearerTokenException`; implement; verify the tests pass.
- [x] 6.4 Write unit tests for `HeaderThenCookieBearerTokenResolver` (header only, cookie only, both with the header winning, malformed header throwing `InvalidBearerTokenException` without falling back to the cookie, neither returning `null`); implement it per design D12; verify the tests pass.
- [x] 6.5 Add `AuthCookieProperties` (`domain` optional, `secure` default `true`) and write unit tests for `AuthCookieFactory`: the login cookie has `helpdesk_token`, `HttpOnly`, `SameSite=Lax`, `Path=/`, `Max-Age` = lifetime, `Secure` only when enabled, `Domain` only when configured; the expiring cookie has an empty value, `Max-Age=0` and the same attributes; implement it; verify the tests pass.
- [x] 6.6 Add `CorsProperties` (`allowedOrigins`, default empty) and write unit tests for `OriginVerificationFilter`: `POST`/`PUT`/`PATCH`/`DELETE` with a disallowed `Origin` give `403 AUTH_ORIGIN_NOT_ALLOWED` as a localized `ProblemDetail` without calling the chain; an allowed `Origin`, a missing `Origin`, and `GET`/`HEAD`/`OPTIONS` pass through; implement it per design D13; verify the tests pass.
- [x] 6.7 Implement `SecurityConfig` per design D7 and D14 (stateless; Spring CSRF/basic/form/logout off; `cors` with the `CorsConfigurationSource`; `OriginVerificationFilter` before `CorsFilter`; `POST /auth/login` and `POST /auth/logout` permitted, everything else authenticated; resource server with the resolver and converter; `@EnableMethodSecurity`) plus `ProblemAuthenticationEntryPoint` and `ProblemAccessDeniedHandler` using `ProblemDetailFactory`; write integration tests for no token, malformed token, tampered token, expired token (header and cookie), unknown path without a token (all `401 AUTH_UNAUTHENTICATED`, Spanish with `Accept-Language: es`), no `JSESSIONID`, and CORS preflights from an allowed and a disallowed origin; verify the tests pass.

## 7. Login endpoint

- [x] 7.1 Write `AuthService` unit tests (delegates to `UserManager.authenticate` and `TokenManager`, maps to `TokenResponse` with `tokenType` `Bearer`); implement `LoginRequest` (`@NotBlank` email and password, localized messages), `TokenResponse` and `AuthService`; verify the tests pass.
- [x] 7.2 Write `@WebMvcTest` tests for `AuthController` (`200` body shape plus the `helpdesk_token` `Set-Cookie` header, `400 VALIDATION_FAILED` with field errors, `401 AUTH_INVALID_CREDENTIALS` with no cookie); implement `POST /auth/login` returning `ResponseEntity<TokenResponse>` with the cookie from `AuthCookieFactory` and `@Slf4j` logging that never logs the password or token; verify the tests pass.
- [x] 7.3 Write `@WebMvcTest` tests for `POST /auth/logout` (`204` and an expiring `helpdesk_token` cookie with and without a token, and with an expired token); implement it in `AuthController`; verify the tests pass.
- [x] 7.4 Write an integration test covering every scenario of the `user-auth` requirements "Login with email and password", "Login sets an HttpOnly auth cookie" and "Login failures do not reveal account state" against Testcontainers; verify it passes.
- [x] 7.5 Write an integration test covering every scenario of the `user-auth` requirements "Token is read from the header first, then the cookie", "Logout clears the auth cookie" and "State-changing requests from untrusted origins are rejected" (the forged `PATCH /users/{id}` leaves the user unchanged), using real tokens and cookies from `POST /auth/login`; verify it passes.

## 8. User management endpoints

- [x] 8.1 Write `UserService` unit tests for create, list (size clamped to 1..100, default 20, fixed sort, `PageResponse` mapping), get by id, current user and status update (mapping to `UserResponse` with no password field); implement `UserService`, `UserResponse`, `PageResponse<T>`, `CreateUserRequest` (validation per spec, localized messages) and `UpdateUserStatusRequest` (`@NotNull active`); verify the tests pass.
- [x] 8.2 Write `@WebMvcTest` tests (with `spring-security-test` JWT/principal support) for `UserController`: `POST /users` (`201` + `Location`, `400`, `403` for non-admin), `GET /users` (filters, `403` for non-admin), `GET /users/{id}` (`404`), `GET /users/me` (all roles), `PATCH /users/{id}` (`200`, `400` missing `active`, `404`, `409` self-deactivation); implement the controller with `@PreAuthorize`, `@AuthenticationPrincipal AuthenticatedUser`, and `/users/{id:\d+}`; verify the tests pass.
- [x] 8.3 Write an integration test for every `user-management` scenario not covered by group 5 (create, role restriction, duplicate email, validation, list filters and size cap, view, me, deactivate/reactivate, self-deactivation) using real tokens from `POST /auth/login`; verify it passes.
- [x] 8.4 Write an integration test for the `user-auth` requirement "Deactivated or removed accounts lose access immediately" (token rejected after deactivation, accepted again after reactivation) and "Role-based authorization" (`403 AUTH_FORBIDDEN` with a Spanish message under `Accept-Language: es`); verify it passes.

## 9. Documentation and final verification

- [x] 9.1 Add `JWT_SECRET`, `JWT_EXPIRATION`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `ADMIN_NAME`, `CORS_ALLOWED_ORIGINS` (example `http://localhost:5173`), `AUTH_COOKIE_DOMAIN` and `AUTH_COOKIE_SECURE` to `.env.example` with comments (secret length rule and a generation command, when to disable secure cookies), and verify a fresh `cp .env.example .env` plus `./mvnw spring-boot:run` starts and seeds the admin once a real secret is set.
- [x] 9.2 Update the README: configuration table rows for the new variables (default, required-when, description), a short "Authentication" section (login request, the `HttpOnly` cookie for browsers with `credentials: 'include'` and the instruction to ignore `accessToken` in the browser, the Bearer header for other clients, logout, the same-site deployment requirement `app.<domain>`/`api.<domain>`, CORS and the `Origin` check, token lifetime, no sign-up, admin bootstrap), and the endpoint list; verify every documented variable name matches `application.properties`.
- [x] 9.3 Run `./mvnw clean verify` (tests and Spotless check) and verify it passes with no failing or skipped tests.
- [x] 9.4 Run `openspec validate add-auth-and-users` and verify it reports the change as valid.

## Workflow follow-up

- Archive the change after review, which creates `openspec/specs/user-auth/spec.md` and `openspec/specs/user-management/spec.md`.
- `add-ticket-lifecycle` adds a listener for `UserDeactivatedEvent` to return a deactivated AGENT's open tickets to `NEW`.
