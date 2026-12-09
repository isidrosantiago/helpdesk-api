# Design

## Context

The repository is a Spring Boot 4.2 skeleton: `HelpdeskApiApplication`, an `application.properties` that imports `.env` through `spring.config.import=optional:file:.env[.properties]`, `ddl-auto=update`, `open-in-view=false`, and a Testcontainers PostgreSQL 17 test configuration. Spring Security is on the classpath with no configuration, so today every request gets Boot's default form/basic login with a generated password. There are no specs, entities, controllers or message bundles yet. See `proposal.md` for motivation and `specs/user-auth/spec.md` and `specs/user-management/spec.md` for the required behavior.

The project's Spring Boot conventions apply: `Controller -> Service -> Manager -> Repository`, `ResponseEntity<T>` with request/response DTOs, `@PreAuthorize` on controller methods, `@AuthenticationPrincipal` for the caller, one `@RestControllerAdvice`, domain exceptions that state whether their message is client-safe, `en`/`es` `MessageSource` bundles, `ddl-auto` instead of migrations, constants in a central class, and `@Slf4j` logging.

## Goals / Non-Goals

**Goals:**
- Stateless JWT authentication built on Spring Security's OAuth2 resource-server support, not a hand-written filter.
- Browser clients keep the token in an `HttpOnly` cookie that JavaScript cannot read, while non-browser clients keep using the `Authorization: Bearer` header.
- CSRF protection that fits a cookie-authenticated JSON API on the same site as its frontend (`app.<domain>` / `api.<domain>`).
- Immediate loss of access on deactivation, with one primary-key lookup per authenticated request.
- Shared error handling, error codes and i18n that later changes reuse as-is.
- A deactivation hook that `add-ticket-lifecycle` can attach to without editing user code.

**Non-Goals:**
- Refresh tokens, token revocation lists (logout only clears the cookie), password reset, self sign-up, editing name/email/role/password of existing users.
- Caching the per-request user lookup.
- Spring Security's synchronizer/double-submit CSRF token (see D13).
- Cross-site deployments (frontend and API on different registrable domains), which would need `SameSite=None` cookies that some browsers block.
- Rate limiting and account lockout after failed logins.

## Package layout

All under `com.isidrosantiago.helpdesk`:

| Package | Contents |
|---|---|
| `controllers` | `AuthController` (`/auth/login`, `/auth/logout`), `UserController` (`/users`) |
| `services` | `AuthService`, `UserService` (orchestration and entity-to-DTO mapping) |
| `managers` | `UserManager` (user rules), `TokenManager` (JWT issuing), `AdminBootstrapManager`, `IssuedToken` (record: token and lifetime) |
| `repositories` | `UserRepository`, `UserAuthStatus` (projection record of the columns needed to authenticate a request) |
| `entities` | `User`, `Role` enum |
| `dtos` | `LoginRequest`, `TokenResponse`, `CreateUserRequest`, `UpdateUserStatusRequest`, `UserResponse`, `PageResponse<T>` |
| `security` | `SecurityConfig`, `ActiveUserJwtAuthenticationConverter`, `AuthenticatedUser`, `ProblemAuthenticationEntryPoint`, `ProblemAccessDeniedHandler`, `ProblemResponseWriter` (writes the error body from filters and entry points), `HeaderThenCookieBearerTokenResolver`, `AuthCookieFactory`, `OriginVerificationFilter`, `OriginNormalizer` (package-private; one definition of "same origin" for CORS and the filter), `AuthenticationUnavailableException` (the token could not be checked because of a system failure, answered with 500 instead of 401) |
| `config` | `JwtProperties` (`@Validated`), `AuthCookieProperties`, `CorsProperties`, `AdminBootstrapProperties` (all `@ConfigurationProperties`, registered by `PropertiesConfig`; the bootstrap settings are validated by `AdminBootstrapManager` only when an admin is needed), `JwtConfig` (`JwtEncoder`/`JwtDecoder`), `PasswordConfig` (BCrypt `PasswordEncoder`), `ClockConfig` (`Clock` bean), `LocaleConfig`, `AdminBootstrapRunner` (runs `AdminBootstrapManager` at startup) |
| `validation` | `MaxUtf8Bytes` constraint and `MaxUtf8BytesValidator` (byte-length limit for passwords, matching BCrypt's 72-byte input) |
| `exceptions` | `DomainException`, `ErrorCode` enum, `GlobalExceptionHandler` (`@RestControllerAdvice`), `ProblemDetailFactory` (builds the localized `ProblemDetail`), `ValidationError` (field and message record) |
| `events` | `UserDeactivatedEvent` |
| `constants` | `AppConstants` (claim names, issuer, pagination limits, field lengths, message key prefixes) |

## Decisions

### D1. JWT via `spring-boot-starter-security-oauth2-resource-server` with an HMAC secret

`JwtConfig` defines a `JwtEncoder` (`NimbusJwtEncoder` over an `ImmutableSecret`) and a `JwtDecoder` (`NimbusJwtDecoder.withSecretKey(...).macAlgorithm(HS256)`) built from `JWT_SECRET`. The decoder validates signature, `exp` (default clock-skew handling) and `iss` (`helpdesk-api`). `SecurityConfig` enables `oauth2ResourceServer(jwt -> ...)`, so `BearerTokenAuthenticationFilter` validates the token. Where the token comes from (header first, then cookie) is decided by a custom `BearerTokenResolver` (D12).

Token claims: `sub` = user id, `role`, `iss`, `iat`, `exp`. No email or name, so tokens carry no personal data beyond the id.

- **Why**: the user asked for the standard resource-server path; it gives tested parsing, signature checks and `WWW-Authenticate` handling for free. A single service both issues and verifies tokens, so a symmetric key is enough.
- **Alternatives**: a custom `OncePerRequestFilter` with jjwt (more code to own and test, rejected by the user); RS256 with a key pair (only useful when other services verify tokens; adds key management for no gain now).
- **Secret rules**: `JWT_SECRET` is required, read as UTF-8 bytes, and MUST be at least 32 bytes (256 bits, the HS256 minimum). `JwtProperties` is `@Validated`, so a missing or short secret fails startup. `JWT_EXPIRATION` is a `java.time.Duration` (`spring.security` style values such as `1h`, `30m`), default `1h`, and MUST be at least 1 second: `JwtProperties` validates it, so `0`, a negative value or `500ms` fails startup with a message naming `JWT_EXPIRATION` instead of issuing tokens that are already expired.

### D2. Per-request active check in the JWT authentication converter

`ActiveUserJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken>` is registered with `jwt.jwtAuthenticationConverter(...)`. It reads `sub`, asks `UserManager` for the user's current `role` and `active` status (a projection query by primary key), and:

- throws `InvalidBearerTokenException` if the user is missing or inactive, which the resource-server filter turns into a `401` through the entry point;
- otherwise returns an authentication whose principal is an `AuthenticatedUser(id, email, role)` record and whose authority is `ROLE_<role>` taken from the database, not from the token;
- if the lookup itself fails (for example the database is down), logs the failure with the user id only (never the token) and throws `AuthenticationUnavailableException`, so the failure is not blamed on the token. It extends `AuthenticationException`, which makes `BearerTokenAuthenticationFilter` call the entry point, and `ProblemAuthenticationEntryPoint` answers `500 INTERNAL_ERROR` (no `WWW-Authenticate`) instead of `401`.

Why not `AuthenticationServiceException`, or letting the exception escape: the bearer-token filter rethrows `AuthenticationServiceException` and any non-authentication exception to the servlet container, whose error dispatch to `/error` requires authentication (see D7) and so answers `401 AUTH_UNAUTHENTICATED`, which would tell the frontend its valid token was rejected during an outage. Permitting `ERROR` dispatches instead would hand the request to Boot's default error body, outside the shared `ProblemDetail` shape, and could not be covered by MockMvc tests.

Controllers then use `@AuthenticationPrincipal AuthenticatedUser user`.

- **Why**: the converter runs exactly once per authenticated request inside Spring Security's own flow, so there is no extra filter and no ordering problem. Reading the role from the database means the token's `role` claim is informational only.
- **Alternatives**: a separate filter after `BearerTokenAuthenticationFilter` (duplicate wiring, easier to misorder); a custom `OAuth2TokenValidator<Jwt>` (validators should be pure and have no clean way to expose the loaded user); short token lifetimes without a lookup (does not meet the "already-issued tokens MUST stop working" decision).
- **Cost**: one indexed primary-key `SELECT` per request, which the user accepted. Caching is a non-goal; it would reintroduce a staleness window.

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant F as BearerTokenAuthenticationFilter
    participant D as JwtDecoder
    participant K as ActiveUserJwtAuthenticationConverter
    participant M as UserManager
    participant DB as PostgreSQL
    participant UC as Controller (@PreAuthorize)
    C->>F: GET /users/me (Bearer header or helpdesk_token cookie)
    F->>F: HeaderThenCookieBearerTokenResolver picks the token (D12)
    F->>D: decode(token)
    alt bad signature / expired / wrong issuer
        D-->>F: JwtException
        F-->>C: 401 AUTH_UNAUTHENTICATED (problem+json)
    end
    D-->>F: Jwt(sub, role, exp)
    F->>K: convert(jwt)
    K->>M: findAuthStatus(sub)
    M->>DB: SELECT id, email, role, active FROM users WHERE id = ?
    DB-->>M: row or none
    alt missing or active = false
        K-->>F: InvalidBearerTokenException
        F-->>C: 401 AUTH_UNAUTHENTICATED
    end
    K-->>F: Authentication(principal = AuthenticatedUser, ROLE_x)
    F->>UC: invoke
    alt role not allowed
        UC-->>C: 403 AUTH_FORBIDDEN
    end
    UC-->>C: 200 response
```

### D3. Login flow and credential checks

`AuthController.login` (`permitAll`) validates `LoginRequest`, then `AuthService` asks `UserManager.authenticate(email, password)`, which normalizes the email, loads the user, and checks `passwordEncoder.matches`. Unknown email, wrong password and inactive account all raise the same `DomainException(AUTH_INVALID_CREDENTIALS)`. When the email is unknown, the manager still runs one BCrypt comparison against a fixed dummy hash so response time does not reveal whether the account exists. `TokenManager` then issues the token. The controller returns the `TokenResponse` body and adds the `Set-Cookie` header built by `AuthCookieFactory` (D12); setting a header is HTTP work, so it stays in the controller, not the service.

`UserManager.authenticate` and `UserManager.create` are deliberately not `@Transactional`. A BCrypt call takes about 100 ms, and inside a transaction it would hold a pooled database connection that long, so a burst of logins could exhaust the pool. Instead the user is read by one short repository call (its own read-only transaction), the password is compared after that call returns, and `create` hashes the password before the single `saveAndFlush`. The existence check and the save are no longer atomic, but the unique constraint `uk_users_email` already settles that race (`DataIntegrityViolationException` becomes `USER_EMAIL_TAKEN`). `UserManagerTransactionBoundaryIntegrationTest` pins the boundary by checking that the encoder never runs inside an active transaction.

We do not use Spring's `AuthenticationManager`/`DaoAuthenticationProvider` for login: the user lookup and rules already live in `UserManager`, and the resource server, not a `UserDetailsService`, authenticates later requests. Boot's generated in-memory user is disabled by defining our own `SecurityFilterChain` and not exposing a `UserDetailsService`.

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant AC as AuthController
    participant AS as AuthService
    participant UM as UserManager
    participant PE as PasswordEncoder (BCrypt)
    participant TM as TokenManager
    participant CF as AuthCookieFactory
    C->>AC: POST /auth/login {email, password} (Origin checked first, D13)
    AC->>AC: @Valid (400 VALIDATION_FAILED)
    AC->>AS: login(request)
    AS->>UM: authenticate(email, password)
    UM->>UM: normalize email (trim, lower-case)
    alt user not found
        UM->>PE: matches(password, DUMMY_HASH)
        UM-->>AS: DomainException AUTH_INVALID_CREDENTIALS
    else wrong password or inactive
        UM-->>AS: DomainException AUTH_INVALID_CREDENTIALS
    end
    UM-->>AS: User
    AS->>TM: issue(user)
    TM-->>AS: token, expiresIn
    AS-->>AC: TokenResponse
    AC->>CF: create(token, expiresIn)
    CF-->>AC: ResponseCookie helpdesk_token (HttpOnly, Secure?, SameSite=Lax, Path=/, Max-Age, Domain?)
    AC-->>C: 200 {accessToken, tokenType: "Bearer", expiresIn} + Set-Cookie
```

### D4. Password hashing

A `PasswordEncoder` bean returns `BCryptPasswordEncoder` (default strength 10). The 72-byte (UTF-8) upper bound in the password policy matches BCrypt's input limit, so no part of a password is silently ignored and `encode` never throws for a validated password. BCrypt counts bytes, not characters, so a character limit would let 37 `ñ` (74 bytes) through validation and fail inside `encode` with a 500. The custom constraint `@MaxUtf8Bytes(72)` enforces the byte limit on both the create request and the bootstrap settings; the 8-character minimum stays a `@Size`.

- **Alternative**: `DelegatingPasswordEncoder` (`{bcrypt}` prefixes). Rejected for now because there is a single algorithm and no legacy hashes; switching later only requires re-encoding at the next login.

### D5. User entity and persistence

`User` maps to table `users` (`user` is a reserved word in PostgreSQL):

| Column | Type | Notes |
|---|---|---|
| `id` | `bigint` identity | `@GeneratedValue(strategy = IDENTITY)` |
| `name` | `varchar(100)` not null | |
| `email` | `varchar(254)` not null, unique | stored normalized; unique constraint `uk_users_email` |
| `password_hash` | `varchar(100)` not null | BCrypt hash, never mapped into DTOs |
| `role` | `varchar(20)` not null | `@Enumerated(STRING)` |
| `active` | `boolean` not null | default `true` |
| `created_at`, `updated_at` | `timestamptz` not null | `@CreationTimestamp` / `@UpdateTimestamp` (`Instant`) |

An index `idx_users_role_active` on (`role`, `active`) supports the list filters and the bootstrap "does an ADMIN exist" query. The per-request lookup uses the primary key.

Case-insensitive uniqueness comes from normalizing in one place (`UserManager.normalizeEmail`: `trim().toLowerCase(Locale.ROOT)`) before every write and lookup, plus the unique constraint. A concurrent duplicate that slips past the `existsByEmail` check hits the constraint; the `DataIntegrityViolationException` is translated to `USER_EMAIL_TAKEN` in the manager.

- **Alternatives**: a `citext` column or a functional `lower(email)` index (both need DDL that `ddl-auto` will not generate, so they would require manual SQL, which the project avoids).
- **Enum note**: `ddl-auto` creates a `CHECK` constraint for `role`. Adding a role later needs manual SQL, which the skill requires that change to list.

### D6. Error model, exceptions and i18n

- `ErrorCode` enum holds `httpStatus`, `messageKey` and `clientSafe` for each code: `AUTH_INVALID_CREDENTIALS` (401), `AUTH_UNAUTHENTICATED` (401), `AUTH_FORBIDDEN` (403), `AUTH_ORIGIN_NOT_ALLOWED` (403), `VALIDATION_FAILED` (400), `MALFORMED_REQUEST` (400, unreadable JSON or bad parameter type), `USER_ROLE_NOT_ALLOWED` (400), `USER_NOT_FOUND` (404), `USER_EMAIL_TAKEN` (409), `USER_SELF_DEACTIVATION` (409), `RESOURCE_NOT_FOUND` (404, unknown path), `METHOD_NOT_ALLOWED` (405), `UNSUPPORTED_MEDIA_TYPE` (415), `REQUEST_REJECTED` (generic client error, 400 by default), `INTERNAL_ERROR` (500, not client-safe). The framework-level codes keep Spring's own 404/405/415 failures from falling into the generic 500 handler. `REQUEST_REJECTED` covers every other Spring `ErrorResponse` with a 4xx status that the advice does not list (for example `406` for an unsupported `Accept` header, or a missing request header): the response keeps the exception's own status, carries a generic localized message (never the exception's text), and is logged at INFO. An `ErrorResponse` with a 5xx status is still an unexpected error.
- `DomainException extends RuntimeException` carries an `ErrorCode` and optional message arguments. Its client-safe flag comes from the code; when the flag is false the handler logs the details and returns the generic `INTERNAL_ERROR` message.
- Responses use Spring's `ProblemDetail` (`application/problem+json`) with `status`, `title`, `detail` (the localized message, also exposed as `message`), `instance` (request path), and extension properties `code`, `timestamp` and, for validation, `errors: [{field, message}]`.
- `GlobalExceptionHandler` (`@RestControllerAdvice`) handles `DomainException`, `MethodArgumentNotValidException`, `HttpMessageNotReadableException`, `MethodArgumentTypeMismatchException`, `AccessDeniedException`/`AuthorizationDeniedException` (thrown by `@PreAuthorize`), `MissingServletRequestParameterException` (as `MALFORMED_REQUEST`), `NoResourceFoundException`, `HttpRequestMethodNotSupportedException`, `HttpMediaTypeNotSupportedException` and a final `Exception` fallback, which maps any other `ErrorResponse` with a 4xx status to `REQUEST_REJECTED` and everything else to `INTERNAL_ERROR`.
- Errors raised inside the security filter chain never reach the advice, so `ProblemAuthenticationEntryPoint` (401), `ProblemAccessDeniedHandler` (403) and `OriginVerificationFilter` (403 `AUTH_ORIGIN_NOT_ALLOWED`) build the same `ProblemDetail` through a shared `ProblemDetailFactory` used by the advice too. One factory keeps the body identical wherever the error starts.
- `messages_en.properties` and `messages_es.properties` (with `messages.properties` as the English default) hold one key per error code (`error.<CODE>`) and every Bean Validation message used by the DTOs (`validation.*`). `spring.messages.basename=messages` and `spring.messages.fallback-to-system-locale=false`. `LocaleConfig` defines an `AcceptHeaderLocaleResolver` with supported locales `en`, `es` and default `en`. Boot's validation auto-configuration already interpolates constraint messages through the `MessageSource`.

```mermaid
sequenceDiagram
    autonumber
    participant UC as UserController
    participant US as UserService
    participant UM as UserManager
    participant H as GlobalExceptionHandler
    participant MS as MessageSource
    UC->>US: create(request, admin)
    US->>UM: create(...)
    UM-->>US: DomainException(USER_EMAIL_TAKEN)
    US-->>H: propagates
    H->>MS: getMessage("error.USER_EMAIL_TAKEN", locale)
    MS-->>H: "Ya existe un usuario con ese correo"
    H-->>UC: 409 problem+json {code, message, status, ...}
```

### D7. Security filter chain

`SecurityConfig` (`@EnableWebSecurity`, `@EnableMethodSecurity`):

- Spring's `csrf` disabled (CSRF protection comes from `SameSite=Lax` plus `OriginVerificationFilter`, D13), `sessionManagement` `STATELESS`, `httpBasic`, `formLogin` and Spring's own `logout` filter disabled (our `POST /auth/logout` is a normal controller endpoint), `requestCache` disabled.
- `cors(...)` enabled with the `CorsConfigurationSource` from D14; Spring's `CorsFilter` answers preflights before authentication.
- `OriginVerificationFilter` is added before `CorsFilter`, so a forged state-changing request is rejected with a `ProblemDetail` body before CORS, authentication or controllers run.
- `oauth2ResourceServer` uses `HeaderThenCookieBearerTokenResolver` (D12).
- `POST /auth/login` and `POST /auth/logout` are `permitAll`; `anyRequest().authenticated()`, including the `/error` path, so unknown paths without a token return `401` (spec "Unknown path without a token").
- Fine-grained rules live on controller methods: `@PreAuthorize("hasRole('ADMIN')")` on `GET/POST /users`, `GET/PATCH /users/{id}`; `@PreAuthorize("isAuthenticated()")` on `GET /users/me`. `/users/me` is mapped as its own method, declared before `/users/{id}`, and `{id}` is constrained to digits (`/users/{id:\\d+}`), so `me` is never parsed as an id.

### D8. Admin bootstrap

`AdminBootstrapManager` runs from an `ApplicationRunner` (`AdminBootstrapRunner`, after the context and JPA are ready) in one transaction:

1. If `userRepository.existsByRole(ADMIN)` is true, log at `INFO` that bootstrap was skipped and return. Settings are not validated in this case, so they may be absent.
2. Otherwise validate `AdminBootstrapProperties` (`helpdesk.bootstrap.admin.email|password|name`, bound from `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `ADMIN_NAME`): email valid, password at least 8 characters and at most 72 bytes in UTF-8, same rules as `POST /users`. Failure throws `IllegalStateException` naming the missing or invalid setting, which stops startup.
3. If the normalized email belongs to a non-admin user, fail startup (do not silently promote).
4. Create the active `ADMIN` (password hashed) and log `INFO` with the id and email, never the password.

`existsByRole` counts deactivated admins too, so deactivating the only admin through the database does not re-seed a second one at the next startup. Validation is manual in step 2 rather than `@Validated` on the properties class, because the settings are only required when bootstrap actually runs.

```mermaid
sequenceDiagram
    autonumber
    participant R as ApplicationRunner
    participant B as AdminBootstrapManager
    participant UR as UserRepository
    participant PE as PasswordEncoder
    R->>B: run()
    B->>UR: existsByRole(ADMIN)
    alt admin exists
        B-->>R: skip (log INFO)
    else no admin
        B->>B: validate ADMIN_EMAIL / ADMIN_PASSWORD
        alt invalid or missing
            B-->>R: IllegalStateException (startup fails)
        end
        B->>UR: findByEmail(normalized)
        alt taken by non-admin
            B-->>R: IllegalStateException (startup fails)
        end
        B->>PE: encode(password)
        B->>UR: save(User ADMIN, active)
        B-->>R: done (log INFO id, email)
    end
```

### D9. Deactivation and the follow-up extension point

`UserManager.updateStatus(actorId, targetId, active)`:

1. Load the target or throw `USER_NOT_FOUND`.
2. If `active == false` and `actorId == targetId`, throw `USER_SELF_DEACTIVATION`.
3. If the value is unchanged, return the user (idempotent, no event).
4. Set `active`, save, log `INFO` (actor id, target id, new status).
5. When the user went from active to inactive, publish `UserDeactivatedEvent(userId, role, actorId)` through `ApplicationEventPublisher`.

The event is published inside the same transaction. In this change nothing listens to it. `add-ticket-lifecycle` will add an `@EventListener` that returns a deactivated AGENT's open tickets to `NEW` and logs a client-visible event; because it runs in the same transaction, a failure there rolls the deactivation back, keeping users and tickets consistent. A reactivation event is not needed yet and is not added.

- **Alternatives**: call a ticket manager directly from `UserManager` (couples the user module to a module that does not exist yet); `@TransactionalEventListener(AFTER_COMMIT)` (ticket cleanup could fail after the user is already deactivated). Change 2 can still choose a different phase if it needs one.

```mermaid
sequenceDiagram
    autonumber
    participant A as Admin client
    participant UC as UserController
    participant US as UserService
    participant UM as UserManager
    participant UR as UserRepository
    participant EP as ApplicationEventPublisher
    A->>UC: PATCH /users/{id} {active: false}
    UC->>US: updateStatus(principal.id, id, false)
    US->>UM: updateStatus(actorId, id, false)
    UM->>UR: findById(id)
    alt not found
        UM-->>A: 404 USER_NOT_FOUND
    else actorId == id
        UM-->>A: 409 USER_SELF_DEACTIVATION
    end
    UM->>UR: save(active = false)
    UM->>EP: publish UserDeactivatedEvent (no listeners yet)
    UM-->>US: User
    US-->>UC: UserResponse
    UC-->>A: 200 {active: false}
    Note over A,EP: The deactivated user's next request fails D2's check with 401
```

### D10. Listing users

`GET /users` takes `role` (optional `Role`), `active` (optional `Boolean`), `page` and `size`. The service builds a `Pageable` with a fixed sort of `createdAt DESC, id DESC` and clamps `size` to 1..100 (default 20), instead of relying on global `spring.data.web.pageable` settings. Filtering uses a Spring Data `Specification` (or derived queries for the four combinations; the implementer may pick, Specification preferred). The response is the project's own `PageResponse<T>` DTO rather than a serialized `Page`, which keeps the JSON contract stable across Spring Data versions. Client-chosen sort is not supported in this change.

### D11. Configuration

New entries in `application.properties`:

```
helpdesk.security.jwt.secret=${JWT_SECRET:}
helpdesk.security.jwt.expiration=${JWT_EXPIRATION:1h}
helpdesk.security.jwt.issuer=helpdesk-api
helpdesk.bootstrap.admin.email=${ADMIN_EMAIL:}
helpdesk.bootstrap.admin.password=${ADMIN_PASSWORD:}
helpdesk.bootstrap.admin.name=${ADMIN_NAME:Administrator}
helpdesk.security.cookie.domain=${AUTH_COOKIE_DOMAIN:}
helpdesk.security.cookie.secure=${AUTH_COOKIE_SECURE:true}
helpdesk.security.cors.allowed-origins=${CORS_ALLOWED_ORIGINS:}
spring.messages.basename=messages
spring.messages.fallback-to-system-locale=false
```

`.env.example` and the README configuration table gain `JWT_SECRET` (required, at least 32 characters; example generation command `openssl rand -base64 48`), `JWT_EXPIRATION` (default `1h`), `ADMIN_EMAIL`, `ADMIN_PASSWORD` (required on first start only), `ADMIN_NAME` (default `Administrator`), `CORS_ALLOWED_ORIGINS` (comma-separated exact origins, default empty; `.env.example` shows `http://localhost:5173`), `AUTH_COOKIE_DOMAIN` (default empty, meaning a host-only cookie) and `AUTH_COOKIE_SECURE` (default `true`; set `false` only for plain-HTTP local development).

### D12. Token transport: `HttpOnly` cookie for browsers, Bearer header for other clients

Login returns the token in the body and sets it as cookie `helpdesk_token`. `HeaderThenCookieBearerTokenResolver implements BearerTokenResolver`:

1. If an `Authorization` header is present, delegate to Spring's `DefaultBearerTokenResolver` (which rejects a malformed `Bearer` value with `InvalidBearerTokenException`) and return its result. A bad header never falls back to the cookie, so a caller can't send a deliberately broken header to switch identities.
2. Otherwise return the `helpdesk_token` cookie's value, or `null` when there is none (the entry point then answers `401`).
3. `SecurityConfig` wraps the resolver so that it returns `null` for `POST /auth/login` and `POST /auth/logout`. The resource-server filter validates any token it finds even on `permitAll` paths, so without this an expired cookie would make login and logout fail with `401` (the spec requires logout to succeed with an expired token, and login must work for a user whose cookie has expired).

`AuthCookieFactory` builds both cookies with Spring's `ResponseCookie`: login uses `HttpOnly`, `SameSite=Lax`, `Path=/`, `Max-Age` = token lifetime, `Secure` from `AuthCookieProperties.secure`, and `Domain` only when configured. Logout produces the same cookie with an empty value and `Max-Age=0`, because the browser only deletes a cookie when name, path and domain match.

- **Why**: an XSS bug in the frontend cannot read an `HttpOnly` cookie, so it cannot steal the token and replay it elsewhere. Same-site hosting (`app.<domain>` and `api.<domain>`) means the browser sends the cookie with `SameSite=Lax`, which works in every browser, including Safari, which blocks third-party cookies. Keeping the header path keeps Postman, curl, tests and future non-browser clients simple.
- **Why the body still has the token**: non-browser clients need it, and the spec keeps one login contract for everyone. Browser frontends SHOULD ignore it and never store it.
- **Why no `Domain` by default**: a host-only cookie on `api.<domain>` is still sent on same-site requests from `app.<domain>`, and it is not exposed to other subdomains. `AUTH_COOKIE_DOMAIN` exists for a setup that genuinely needs a shared parent domain.
- **Alternatives**: token in `localStorage` with only the Bearer header (simplest, but any XSS can steal the token); token in memory only (lost on every reload, and there are no refresh tokens); cookie only, without the header (breaks tooling and tests for no security gain, because the header is never sent by a browser automatically); cross-site cookies with `SameSite=None` (blocked by Safari and privacy settings, so it is a non-goal); a `__Host-` cookie name prefix (forbids `Domain`, which conflicts with the configurable domain).

```mermaid
sequenceDiagram
    autonumber
    participant B as Browser (app.example.com)
    participant O as OriginVerificationFilter
    participant AC as AuthController
    participant CF as AuthCookieFactory
    B->>O: POST /auth/logout (Origin: https://app.example.com, Cookie: helpdesk_token)
    alt Origin present and not allowed
        O-->>B: 403 AUTH_ORIGIN_NOT_ALLOWED
    end
    O->>AC: logout() (permitAll, token not required)
    AC->>CF: expire()
    CF-->>AC: ResponseCookie helpdesk_token="" Max-Age=0 (same Path/Domain/Secure/SameSite)
    AC-->>B: 204 + Set-Cookie
    Note over B,AC: The token is not revoked. A copied token works until exp or deactivation.
```

### D13. CSRF protection: `SameSite=Lax` plus an `Origin` allow-list check

Because the browser attaches the cookie automatically, cookie authentication needs CSRF protection. Two layers:

1. **`SameSite=Lax`** stops the browser from sending the cookie on cross-site sub-requests (`fetch`, form `POST`, `img`). It still sends it on top-level `GET` navigations, which is safe because `GET` never changes state in this API.
2. **`OriginVerificationFilter`** (a `OncePerRequestFilter`) rejects every `POST`, `PUT`, `PATCH` and `DELETE` whose `Origin` header is present and not in `CorsProperties.allowedOrigins`, with `403 AUTH_ORIGIN_NOT_ALLOWED`. Browsers always send `Origin` on cross-origin requests and on same-origin non-`GET` requests, so a forged browser request cannot omit it. Requests without `Origin` come from non-browser clients, which cannot carry a victim's cookie, so they pass. This layer also covers what `SameSite` cannot: other subdomains of the same site (for example a compromised `blog.<domain>`) count as same-site.

- **Why not Spring's CSRF token**: the synchronizer and double-submit patterns need the frontend to read a token. A cookie set by `api.<domain>` is not readable by JavaScript on `app.<domain>` unless it is scoped to the parent domain, which exposes it to every subdomain, and an extra endpoint to fetch the token adds a round trip and state. For a JSON API with a known frontend origin list, the `Origin` check gives the same protection with no frontend work.
- **Why the filter runs before `CorsFilter`**: Spring's `DefaultCorsProcessor` also rejects disallowed cross-origin requests, but with a plain-text `403` and only when CORS applies. The explicit filter gives a localized `ProblemDetail` body and keeps CSRF protection working even if CORS settings change.
- **Alternatives**: require a custom header such as `X-Requested-With` (forces a preflight but is weaker, because it relies on CORS staying strict); rely on `SameSite` alone (misses same-site subdomains and older browsers).

### D14. CORS

`SecurityConfig` exposes a `CorsConfigurationSource` built from `CorsProperties`: the exact `allowedOrigins` (no wildcard and no patterns, because credentials are allowed), `allowCredentials(true)`, methods `GET, POST, PATCH, PUT, DELETE, OPTIONS`, request headers `Authorization, Content-Type, Accept-Language`, exposed header `Location`, and `maxAge` 1 hour for preflight caching. An empty list (the default) allows no browser to make state-changing calls: browsers send `Origin` on same-origin `POST`/`PATCH` as well (D13), so with an empty list only non-browser clients can make them, and the frontend origin must be listed even when it is served from the same host. That is a safe default for a forgotten setting. The frontend must call the API with `fetch(url, { credentials: 'include' })`.

Origins are compared the way Spring's `CorsConfiguration` compares them: trimmed, one trailing slash ignored, case ignored. `OriginNormalizer` is the single implementation of that rule; it normalizes the configured list for both the `CorsConfiguration` and `OriginVerificationFilter`, and the incoming `Origin` header in the filter, so the preflight check and the `403 AUTH_ORIGIN_NOT_ALLOWED` check cannot disagree (for example `CORS_ALLOWED_ORIGINS=https://App.Example.com/` allows `https://app.example.com`). Blank entries are dropped.

- **Alternative**: `allowedOriginPatterns` (for example `https://*.example.com`). Rejected because a pattern combined with credentials trusts every current and future subdomain.

Tests: test-only values for the JWT secret and admin credentials are supplied through a shared test configuration (for example `@TestPropertySource` or `properties` on the integration-test base annotation), not through `src/test/resources/application.properties`, which would shadow the main file. `TestHelpdeskApiApplication` (`spring-boot:test-run`) keeps reading `.env`.

## Risks / Trade-offs

- [A leaked `JWT_SECRET` lets anyone mint tokens for any user id] → Secret is required, minimum 256 bits, only in `.env`/environment, never logged; rotating it invalidates all tokens, which is acceptable because tokens are short-lived and users can log in again.
- [One database query per authenticated request] → Primary-key lookup on a small table; accepted by the user. A cache can be added later with an explicit staleness bound if needed.
- [No refresh tokens: users log in again every hour] → Accepted scope; lifetime is configurable.
- [No brute-force protection on `/auth/login`] → BCrypt cost slows guessing; rate limiting is a non-goal and can be added at the gateway or in a later change.
- [Concurrent creation with the same email] → Unique constraint plus translation of `DataIntegrityViolationException` to `409`.
- [`ddl-auto=update` cannot drop or alter the table later] → The table is new; future changes that rename or narrow columns or add a `Role` value must list manual SQL, as the project rules require.
- [Bootstrap credentials stay in `.env` after first start] → Documented: they are ignored once an ADMIN exists and can be removed; the admin should change them out of band (no password change endpoint exists yet).
- [Same-transaction deactivation listener in change 2 can make deactivation slow or fail] → Intentional for consistency; change 2 owns that trade-off.
- [The login body still contains the token, so a careless frontend could store it in `localStorage`] → Documented in the README: browser frontends rely on the cookie and ignore `accessToken`.
- [Logout does not revoke the token] → A copied token works until it expires (default 1 hour) or the user is deactivated; revocation lists are a non-goal.
- [Same-site deployment is required for the cookie] → Frontend and API must share a registrable domain (custom domain, not `*.amplifyapp.com` + `*.onrender.com`, which are on the Public Suffix List). Without one, clients fall back to the Bearer header, which still works.
- [Safari refuses `Secure` cookies on `http://localhost`] → `AUTH_COOKIE_SECURE=false` for local development only; the default stays `true`.
- [A misconfigured `CORS_ALLOWED_ORIGINS` blocks the frontend's writes with `403`] → The error code `AUTH_ORIGIN_NOT_ALLOWED` names the cause, and the default empty list fails safe rather than open.

## Migration Plan

1. Deploy normally; Hibernate creates `users` and its constraints on first start.
2. Before the first start, set `JWT_SECRET`, `ADMIN_EMAIL` and `ADMIN_PASSWORD` in `.env`; the admin is seeded once.
3. Rollback: see `proposal.md` (Rollback Plan): revert the commits and run `DROP TABLE IF EXISTS users;` on databases that already ran the change.

## Assumptions

Defaults chosen where the user did not decide. Each can be changed before implementation by updating the specs and this design.

1. **Login identifier**: email, trimmed and lower-cased, unique across active and inactive users.
2. **Password policy**: at least 8 characters and at most 72 bytes in UTF-8, no composition rules (72 bytes is the BCrypt limit). The same policy applies to the bootstrap admin password.
3. **User fields**: `id` (`bigint` identity, not UUID), `name` (1-100 characters), `email` (max 254), `role`, `active`, `createdAt`, `updatedAt`. No other profile fields.
4. **Admins cannot create ADMIN users** through the API (`400 USER_ROLE_NOT_ALLOWED`). The only admin creation path is the bootstrap.
5. **Admins cannot deactivate themselves** (`409 USER_SELF_DEACTIVATION`). An ADMIN may deactivate another ADMIN (only possible if extra admins were added outside the API).
6. **`PATCH /users/{id}` accepts only `active`** in this change. Name, email, role and password changes are out of scope; roles are fixed at creation.
7. **`GET /users`** is ADMIN-only, paginated (default 20, max 100, zero-based), sorted newest first, with optional `role` and `active` filters; no free-text search and no client-chosen sort.
8. **`GET /users/me`** is available to every authenticated role and returns the same representation as `GET /users/{id}`.
9. **`GET /users/{id}`** is ADMIN-only. AGENT or CLIENT access to other users' profiles is deferred to the ticket change if it needs it.
10. **JWT**: HS256, issuer `helpdesk-api`, claims `sub` (user id) and `role`; default lifetime `1h` via `JWT_EXPIRATION`; `JWT_SECRET` required with at least 32 bytes; login response `{accessToken, tokenType: "Bearer", expiresIn}` plus the `helpdesk_token` cookie.
11. **Authorization source**: the role used for authorization is read from the database on each request, not trusted from the token.
12. **Status codes**: `401` for missing, invalid, expired or deactivated-user tokens and for failed logins (one generic code for unknown email, wrong password and deactivated account); `403` for a valid user with the wrong role and for a state-changing request from a disallowed `Origin`; `400` for validation, malformed JSON and the ADMIN-role request; `404` for unknown users; `409` for duplicate email and self-deactivation; `500` with a generic message for unexpected errors. Unknown paths return `401` without a token and `404` with one.
13. **Error body**: RFC 9457 `ProblemDetail` (`application/problem+json`) with extra `code`, `message`, `timestamp` and `errors` fields.
14. **Language**: chosen from `Accept-Language`; supported `en` and `es`, default `en`.
15. **Bootstrap**: runs only when no ADMIN (active or not) exists; requires `ADMIN_EMAIL` and `ADMIN_PASSWORD` then and fails startup if they are missing, invalid, or the email belongs to a non-admin; optional `ADMIN_NAME` defaults to `Administrator` (also when it is set but blank, such as `ADMIN_NAME=` in `.env`, which the property placeholder default does not cover); existing admins are never modified.
16. **Deactivation hook**: a `UserDeactivatedEvent` published synchronously inside the deactivation transaction, only on an active-to-inactive transition.
17. **Table name** `users`, with `password_hash` as the password column.
18. **Auth cookie**: named `helpdesk_token`, `HttpOnly`, `SameSite=Lax`, `Path=/`, `Max-Age` = token lifetime, `Secure` by default (`AUTH_COOKIE_SECURE`), host-only unless `AUTH_COOKIE_DOMAIN` is set.
19. **Token lookup order**: `Authorization` header first; the cookie only when the header is absent; an invalid header never falls back to the cookie.
20. **Logout**: `POST /auth/logout`, unauthenticated, always `204`, expires the cookie, does not revoke the token.
21. **Origin check**: applies to `POST`, `PUT`, `PATCH`, `DELETE`, including login and logout; requests without an `Origin` header pass; rejection is `403 AUTH_ORIGIN_NOT_ALLOWED`.
22. **CORS**: exact origins from `CORS_ALLOWED_ORIGINS` (default none), credentials allowed, no wildcard or patterns, `Location` exposed.

## Open Questions

None that block implementation. The assumptions above are the points for the user to review.
