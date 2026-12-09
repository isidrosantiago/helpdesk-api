# user-auth Specification

## Purpose

Lets registered users prove who they are with their email and password, receive a stateless access token (as an `HttpOnly` cookie for browsers, or a bearer token for other clients), and use it to call every protected endpoint of the helpdesk API, while protecting browser sessions against cross-site request forgery.

## Requirements

### Requirement: Login with email and password
The system SHALL expose `POST /auth/login`, accepting `email` and `password`, without requiring authentication. The email MUST be matched case-insensitively after trimming surrounding whitespace. On success the system MUST respond `200` with `accessToken`, `tokenType` (always `Bearer`) and `expiresIn` (lifetime in seconds).

#### Scenario: Successful login
- **GIVEN** an active user with email `agent@example.com` and password `S3cretPass`
- **WHEN** a client sends `POST /auth/login` with `{"email": "agent@example.com", "password": "S3cretPass"}`
- **THEN** the response status is `200`
- **AND** the body contains a non-empty `accessToken`, `tokenType` equal to `Bearer` and a positive `expiresIn`

#### Scenario: Email is matched case-insensitively
- **GIVEN** an active user with email `agent@example.com` and password `S3cretPass`
- **WHEN** a client sends `POST /auth/login` with email ` Agent@Example.COM ` and password `S3cretPass`
- **THEN** the response status is `200` and an access token is returned

### Requirement: Login sets an HttpOnly auth cookie
A successful login MUST also set the cookie `helpdesk_token` holding the same token, with `HttpOnly`, `SameSite=Lax`, `Path=/` and `Max-Age` equal to `expiresIn`. The cookie MUST carry `Secure` unless secure cookies are disabled by configuration, and MUST carry a `Domain` attribute only when a cookie domain is configured. A failed login MUST NOT set it.

#### Scenario: Login sets the auth cookie
- **GIVEN** an active user, a token lifetime of 1 hour, secure cookies enabled and no cookie domain configured
- **WHEN** the user logs in successfully
- **THEN** the response has a `Set-Cookie` header for `helpdesk_token` whose value equals the body's `accessToken`
- **AND** the cookie has `HttpOnly`, `Secure`, `SameSite=Lax`, `Path=/` and `Max-Age=3600`, and no `Domain` attribute

#### Scenario: Insecure cookie for local development
- **GIVEN** secure cookies are disabled by configuration
- **WHEN** a user logs in successfully
- **THEN** the `helpdesk_token` cookie does not have the `Secure` attribute and keeps `HttpOnly` and `SameSite=Lax`

#### Scenario: Failed login sets no cookie
- **GIVEN** an active user with email `agent@example.com`
- **WHEN** a client sends `POST /auth/login` with that email and a wrong password
- **THEN** the response status is `401` and the response has no `Set-Cookie` header for `helpdesk_token`

### Requirement: Login failures do not reveal account state
The system MUST reject a login with `401` and the same error code and message whenever the email is unknown, the password is wrong, or the account is deactivated, so a caller cannot tell which case occurred.

#### Scenario: Wrong password
- **GIVEN** an active user with email `agent@example.com`
- **WHEN** a client sends `POST /auth/login` with that email and a wrong password
- **THEN** the response status is `401`
- **AND** the error code is `AUTH_INVALID_CREDENTIALS`

#### Scenario: Unknown email
- **GIVEN** no user with email `ghost@example.com`
- **WHEN** a client sends `POST /auth/login` with that email and any password
- **THEN** the response status is `401`
- **AND** the error code is `AUTH_INVALID_CREDENTIALS`

#### Scenario: Deactivated account
- **GIVEN** a deactivated user with email `former@example.com` and password `S3cretPass`
- **WHEN** a client sends `POST /auth/login` with those credentials
- **THEN** the response status is `401`
- **AND** the error code is `AUTH_INVALID_CREDENTIALS`

### Requirement: Login request validation
The system MUST reject a login request with `400` and error code `VALIDATION_FAILED` when `email` or `password` is missing or blank, listing each invalid field.

#### Scenario: Missing password
- **GIVEN** any state
- **WHEN** a client sends `POST /auth/login` with `{"email": "agent@example.com"}`
- **THEN** the response status is `400`
- **AND** the error code is `VALIDATION_FAILED` and the field errors include `password`

### Requirement: Access tokens are signed and expire
Access tokens SHALL be signed by the server, identify the user, and expire after a configurable lifetime (default one hour, at least one second). The system MUST reject with `401` any token that is missing, malformed, has an invalid signature, or is expired.

#### Scenario: Expired token
- **GIVEN** an access token whose expiration time has passed
- **WHEN** a client calls `GET /users/me` with `Authorization: Bearer <token>`
- **THEN** the response status is `401`
- **AND** the error code is `AUTH_UNAUTHENTICATED`

#### Scenario: Tampered token
- **GIVEN** a valid access token whose payload has been modified after signing
- **WHEN** a client calls `GET /users/me` with that token
- **THEN** the response status is `401`

#### Scenario: Lifetime below one second
- **GIVEN** the token lifetime is configured as `0`, a negative value or `500ms`
- **WHEN** the application starts
- **THEN** startup fails with an error naming `JWT_EXPIRATION`

#### Scenario: Configured lifetime is reported
- **GIVEN** the token lifetime is configured as 30 minutes
- **WHEN** a user logs in successfully
- **THEN** `expiresIn` is `1800`

### Requirement: Every other endpoint requires authentication
Every endpoint other than `POST /auth/login` and `POST /auth/logout` MUST require a valid access token, sent either as `Authorization: Bearer <token>` or in the `helpdesk_token` cookie. Requests without one MUST be rejected with `401` and error code `AUTH_UNAUTHENTICATED`. The API SHALL NOT create server-side sessions, and the only cookie it sets is `helpdesk_token` (set by login, cleared by logout).

#### Scenario: No token
- **GIVEN** any state
- **WHEN** a client calls `GET /users/me` without an `Authorization` header and without the `helpdesk_token` cookie
- **THEN** the response status is `401`
- **AND** the error code is `AUTH_UNAUTHENTICATED`

#### Scenario: Unknown path without a token
- **GIVEN** any state
- **WHEN** a client calls `GET /does-not-exist` without a token
- **THEN** the response status is `401`

#### Scenario: Stateless responses
- **GIVEN** an active user
- **WHEN** the user logs in and then calls `GET /users/me` with the token
- **THEN** neither response sets a server session cookie (such as `JSESSIONID`)
- **AND** the `GET /users/me` response sets no cookie at all

### Requirement: Token is read from the header first, then the cookie
The system MUST look for the access token in the `Authorization: Bearer` header first and, only when that header is absent, in the `helpdesk_token` cookie. When the header is present, its token alone decides the outcome: an invalid header token MUST be rejected with `401` even if the cookie holds a valid token. Every check that applies to header tokens (signature, expiry, issuer, active account) MUST apply equally to cookie tokens.

#### Scenario: Authenticated with the cookie only
- **GIVEN** an active user who logged in and holds the `helpdesk_token` cookie
- **WHEN** the client calls `GET /users/me` with that cookie and no `Authorization` header
- **THEN** the response status is `200` and the body is that user's profile

#### Scenario: Header takes precedence over the cookie
- **GIVEN** a `helpdesk_token` cookie holding a valid token for user A
- **AND** an `Authorization` header holding a valid token for user B
- **WHEN** the client calls `GET /users/me`
- **THEN** the response status is `200` and the body is user B's profile

#### Scenario: Invalid header does not fall back to the cookie
- **GIVEN** a `helpdesk_token` cookie holding a valid token
- **AND** an `Authorization: Bearer` header holding a malformed token
- **WHEN** the client calls `GET /users/me`
- **THEN** the response status is `401`
- **AND** the error code is `AUTH_UNAUTHENTICATED`

#### Scenario: Expired cookie token
- **GIVEN** a `helpdesk_token` cookie holding a token whose expiration time has passed
- **WHEN** the client calls `GET /users/me` with that cookie and no `Authorization` header
- **THEN** the response status is `401`
- **AND** the error code is `AUTH_UNAUTHENTICATED`

### Requirement: Logout clears the auth cookie
The system SHALL expose `POST /auth/logout`, which does not require authentication and MUST respond `204` with a `Set-Cookie` header that expires `helpdesk_token` (empty value, `Max-Age=0`) using the same `Path`, `Domain`, `Secure`, `HttpOnly` and `SameSite` attributes as login. Logout MUST succeed whether or not the caller sends a token, and whether that token is valid or expired. Logout SHALL NOT revoke the token: a copy of the token stays valid until it expires or its user is deactivated.

#### Scenario: Logout with a valid cookie
- **GIVEN** a browser holding a valid `helpdesk_token` cookie
- **WHEN** it sends `POST /auth/logout`
- **THEN** the response status is `204`
- **AND** the response sets `helpdesk_token` to an empty value with `Max-Age=0`, `Path=/` and `HttpOnly`

#### Scenario: Logout without a token
- **GIVEN** a client with no `helpdesk_token` cookie and no `Authorization` header
- **WHEN** it sends `POST /auth/logout`
- **THEN** the response status is `204` and the response still expires `helpdesk_token`

#### Scenario: Logout does not revoke the token
- **GIVEN** an active user's valid token copied before logout
- **WHEN** the user logs out and the copied token is then sent as `Authorization: Bearer <token>` to `GET /users/me`
- **THEN** the response status is `200`

### Requirement: Cross-origin access is limited to configured frontend origins
The system SHALL answer CORS requests only for the exact origins in its configured allowed-origins list. For an allowed origin, responses MUST include `Access-Control-Allow-Origin` with that exact origin (never `*`) and `Access-Control-Allow-Credentials: true`, so browsers send and accept the auth cookie. A request whose `Origin` is not allowed MUST NOT receive any `Access-Control-Allow-*` headers.

#### Scenario: Preflight from an allowed origin
- **GIVEN** the allowed origins are `https://app.example.com`
- **WHEN** a browser sends `OPTIONS /users` with `Origin: https://app.example.com` and `Access-Control-Request-Method: POST`
- **THEN** the response includes `Access-Control-Allow-Origin: https://app.example.com` and `Access-Control-Allow-Credentials: true`
- **AND** the preflight does not require authentication

#### Scenario: Preflight from a disallowed origin
- **GIVEN** the allowed origins are `https://app.example.com`
- **WHEN** a browser sends `OPTIONS /users` with `Origin: https://evil.example.net` and `Access-Control-Request-Method: POST`
- **THEN** the response has no `Access-Control-Allow-Origin` header

### Requirement: State-changing requests from untrusted origins are rejected
The system MUST reject every `POST`, `PUT`, `PATCH` and `DELETE` request, login and logout included, whose `Origin` header is present and not in the allowed-origins list, with `403` and error code `AUTH_ORIGIN_NOT_ALLOWED`, before authentication or business logic runs. Origins MUST be compared ignoring letter case and a trailing slash. Requests without an `Origin` header MUST NOT be rejected by this check. `GET`, `HEAD` and `OPTIONS` requests MUST NOT change server state.

#### Scenario: Forged cross-site request
- **GIVEN** an ADMIN's browser holding a valid `helpdesk_token` cookie
- **AND** the allowed origins are `https://app.example.com`
- **WHEN** a page on `https://evil.example.net` makes the browser send `PATCH /users/7` with `Origin: https://evil.example.net` and the cookie
- **THEN** the response status is `403`
- **AND** the error code is `AUTH_ORIGIN_NOT_ALLOWED`
- **AND** user 7 is unchanged

#### Scenario: Allowed origin
- **GIVEN** the allowed origins are `https://app.example.com`
- **WHEN** a browser sends `POST /auth/login` with valid credentials and `Origin: https://app.example.com`
- **THEN** the response status is `200`

#### Scenario: Allowed origin configured with a trailing slash or different case
- **GIVEN** the allowed origins are `https://App.Example.com/`
- **WHEN** a browser sends `POST /auth/login` with valid credentials and `Origin: https://app.example.com`
- **THEN** the response status is `200`

#### Scenario: Request without an Origin header
- **GIVEN** an ADMIN's valid token
- **WHEN** a non-browser client sends `PATCH /users/7` with `Authorization: Bearer <token>` and no `Origin` header
- **THEN** the request is not rejected by the origin check

### Requirement: Deactivated or removed accounts lose access immediately
On every authenticated request the system MUST confirm that the token's user still exists and is active. If not, the request MUST be rejected with `401` and error code `AUTH_UNAUTHENTICATED`, even when the token is otherwise valid and unexpired. If that check cannot be made because of a system failure, the response MUST be `500` with error code `INTERNAL_ERROR`, never `401`.

#### Scenario: Token of a user deactivated after login
- **GIVEN** an AGENT who logged in and holds an unexpired token
- **AND** an ADMIN then deactivates that AGENT
- **WHEN** the AGENT calls `GET /users/me` with the earlier token
- **THEN** the response status is `401`
- **AND** the error code is `AUTH_UNAUTHENTICATED`

#### Scenario: Database failure during the account check
- **GIVEN** a valid unexpired token and a database that fails the account lookup
- **WHEN** the client calls `GET /users/me` with that token
- **THEN** the response status is `500` and the error code is `INTERNAL_ERROR`
- **AND** the token value is not written to logs

#### Scenario: Token works again after reactivation
- **GIVEN** a user whose unexpired token was rejected because the account was deactivated
- **AND** an ADMIN then reactivates the account
- **WHEN** the user calls `GET /users/me` with the same unexpired token
- **THEN** the response status is `200`

### Requirement: Role-based authorization
Each authenticated user SHALL act with exactly one role (`CLIENT`, `AGENT` or `ADMIN`), taken from their current account. When an authenticated user calls an endpoint their role does not allow, the system MUST respond `403` with error code `AUTH_FORBIDDEN`.

#### Scenario: Non-admin calls an admin endpoint
- **GIVEN** an authenticated CLIENT
- **WHEN** the CLIENT calls `GET /users`
- **THEN** the response status is `403`
- **AND** the error code is `AUTH_FORBIDDEN`

### Requirement: Credentials are never exposed
The system MUST store passwords only as salted one-way hashes. Passwords and password hashes MUST NOT appear in any response. Access tokens MUST NOT appear in any response other than the login response's `accessToken` and its `helpdesk_token` cookie. None of these values may be written to logs.

#### Scenario: Stored password is hashed
- **GIVEN** a user created with password `S3cretPass`
- **WHEN** the stored user record is inspected
- **THEN** the stored password value is not `S3cretPass` and verifies against `S3cretPass` with the configured hash function

### Requirement: Localized error responses
Every error response SHALL be a JSON problem document containing at least `status`, `code` and a human-readable `message`. The `message` MUST be in Spanish when the request's `Accept-Language` prefers `es`, and in English otherwise. Error details that are not safe for clients MUST NOT be returned.

#### Scenario: Spanish error message
- **GIVEN** any state
- **WHEN** a client calls `GET /users/me` without a token and with `Accept-Language: es`
- **THEN** the response status is `401`
- **AND** the `message` is the Spanish translation for `AUTH_UNAUTHENTICATED`

#### Scenario: Client error classified by the framework
- **GIVEN** a request the framework itself rejects, such as `GET /users/me` with `Accept: application/xml`
- **WHEN** the error reaches the client
- **THEN** the response status is the framework's own `4xx` status (here `406`) with error code `REQUEST_REJECTED` and a generic localized message
- **AND** it is not logged as an error

#### Scenario: Unexpected server error
- **GIVEN** an unexpected internal failure while handling a request
- **WHEN** the error reaches the client
- **THEN** the response status is `500` with error code `INTERNAL_ERROR` and a generic localized message
- **AND** no exception class name, stack trace or SQL appears in the body
