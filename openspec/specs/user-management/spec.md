# user-management Specification

## Purpose

Defines helpdesk user accounts and their lifecycle: the bootstrap administrator, admin-only account creation, listing and viewing accounts, reading one's own profile, and deactivating or reactivating accounts without deleting them.

## Requirements

### Requirement: User account data
Each user SHALL have an identifier, a name, a unique email, exactly one role (`CLIENT`, `AGENT` or `ADMIN`), an `active` flag, and creation and last-update timestamps. Emails MUST be stored trimmed and lower-cased, and MUST be unique regardless of letter case. User responses SHALL contain `id`, `name`, `email`, `role`, `active`, `createdAt` and `updatedAt`, and MUST NOT contain any password field.

#### Scenario: User response shape
- **GIVEN** an existing user
- **WHEN** an ADMIN calls `GET /users/{id}` for that user
- **THEN** the body contains `id`, `name`, `email`, `role`, `active`, `createdAt` and `updatedAt`
- **AND** the body contains no `password` or password hash field

### Requirement: Bootstrap administrator
At startup, if no user with role `ADMIN` exists, the system SHALL create an active `ADMIN` from the configured admin email and password (`ADMIN_EMAIL`, `ADMIN_PASSWORD`). If an `ADMIN` already exists, startup MUST NOT create or change any user, and the admin settings MAY be absent.

#### Scenario: First startup seeds the admin
- **GIVEN** an empty user store and `ADMIN_EMAIL=admin@example.com`, `ADMIN_PASSWORD=ChangeMe123`
- **WHEN** the application starts
- **THEN** an active `ADMIN` with email `admin@example.com` exists
- **AND** that admin can log in with `ChangeMe123`

#### Scenario: Later startups leave the admin untouched
- **GIVEN** an existing `ADMIN` account
- **AND** the configured `ADMIN_PASSWORD` differs from that admin's password
- **WHEN** the application starts
- **THEN** no user is created
- **AND** the existing admin's password is unchanged

### Requirement: Bootstrap fails fast on invalid settings
When the bootstrap administrator is needed and the admin email or password is missing or invalid, or the email already belongs to a non-admin user, the application MUST fail to start with an error that names the problem, without logging the password.

#### Scenario: Missing admin password
- **GIVEN** an empty user store and no `ADMIN_PASSWORD` configured
- **WHEN** the application starts
- **THEN** startup fails with an error stating that the admin password is required

#### Scenario: Admin email taken by a client
- **GIVEN** no `ADMIN` exists and a `CLIENT` with email `admin@example.com` exists
- **AND** `ADMIN_EMAIL=admin@example.com`
- **WHEN** the application starts
- **THEN** startup fails with an error stating that the admin email is already in use

### Requirement: Admin creates users
An `ADMIN` SHALL create users with `POST /users`, providing `name`, `email`, `password` and `role`. The role MUST be `CLIENT` or `AGENT`. New users MUST be active. On success the system MUST respond `201` with the created user and a `Location` header pointing to `/users/{id}`. There SHALL NOT be any public sign-up endpoint.

#### Scenario: Admin creates an agent
- **GIVEN** an authenticated ADMIN
- **WHEN** the ADMIN sends `POST /users` with `{"name": "Ana", "email": "Ana@Example.com", "password": "S3cretPass", "role": "AGENT"}`
- **THEN** the response status is `201` with a `Location` header for the new user
- **AND** the body has `email` equal to `ana@example.com`, `role` `AGENT` and `active` `true`
- **AND** the new user can log in with `S3cretPass`

#### Scenario: Email with surrounding whitespace
- **GIVEN** an authenticated ADMIN
- **WHEN** the ADMIN sends `POST /users` with email `"  Pat@Example.com "` and otherwise valid fields
- **THEN** the response status is `201` and the body has `email` equal to `pat@example.com`

#### Scenario: Non-admin cannot create users
- **GIVEN** an authenticated AGENT
- **WHEN** the AGENT sends a valid `POST /users`
- **THEN** the response status is `403`

### Requirement: Admin role cannot be assigned through the API
The system MUST reject `POST /users` with `400` and error code `USER_ROLE_NOT_ALLOWED` when the requested role is `ADMIN`.

#### Scenario: Admin tries to create another admin
- **GIVEN** an authenticated ADMIN
- **WHEN** the ADMIN sends `POST /users` with role `ADMIN`
- **THEN** the response status is `400`
- **AND** the error code is `USER_ROLE_NOT_ALLOWED`
- **AND** no user is created

### Requirement: Email addresses are unique
The system MUST reject creating a user whose email, compared case-insensitively after trimming, already belongs to any user, active or not, with `409` and error code `USER_EMAIL_TAKEN`. Only a violation of the email uniqueness rule MUST be reported that way; any other data failure is an internal error.

#### Scenario: Duplicate email with different case
- **GIVEN** a user with email `ana@example.com`
- **WHEN** an ADMIN sends `POST /users` with email `ANA@example.com`
- **THEN** the response status is `409`
- **AND** the error code is `USER_EMAIL_TAKEN`

#### Scenario: Email of a deactivated user
- **GIVEN** a deactivated user with email `old@example.com`
- **WHEN** an ADMIN sends `POST /users` with email `old@example.com`
- **THEN** the response status is `409`

### Requirement: New user input validation
The system MUST reject `POST /users` with `400` and error code `VALIDATION_FAILED`, listing each invalid field, when `name` is blank or longer than 100 characters, `email` is not a valid address or longer than 254 characters, `password` is blank, has fewer than 8 characters or takes more than 72 bytes in UTF-8 (BCrypt's input limit), or `role` is missing or unknown.

#### Scenario: Short password
- **GIVEN** an authenticated ADMIN
- **WHEN** the ADMIN sends `POST /users` with a 7-character password
- **THEN** the response status is `400`
- **AND** the field errors include `password`

#### Scenario: Password over 72 bytes
- **GIVEN** an authenticated ADMIN
- **WHEN** the ADMIN sends `POST /users` with a password of 37 `ñ` characters (74 bytes in UTF-8)
- **THEN** the response status is `400` and the error code is `VALIDATION_FAILED`
- **AND** the field errors include `password`

#### Scenario: Invalid email and blank name
- **GIVEN** an authenticated ADMIN
- **WHEN** the ADMIN sends `POST /users` with email `not-an-email` and name `" "`
- **THEN** the response status is `400`
- **AND** the field errors include `email` and `name`

### Requirement: Admin lists users
An `ADMIN` SHALL list users with `GET /users`, paginated by `page` (zero-based, default 0) and `size` (default 20, maximum 100), newest first. The list MAY be filtered by `role` and by `active`. The response SHALL contain `content`, `page`, `size`, `totalElements` and `totalPages`.

#### Scenario: Filter active agents
- **GIVEN** two active AGENTs, one deactivated AGENT and one CLIENT
- **WHEN** an ADMIN calls `GET /users?role=AGENT&active=true`
- **THEN** the response status is `200`
- **AND** `content` contains exactly the two active AGENTs and `totalElements` is `2`

#### Scenario: Page size is capped
- **GIVEN** an authenticated ADMIN
- **WHEN** the ADMIN calls `GET /users?size=500`
- **THEN** the response `size` is `100`

#### Scenario: Non-admin cannot list users
- **GIVEN** an authenticated AGENT
- **WHEN** the AGENT calls `GET /users`
- **THEN** the response status is `403`

### Requirement: Admin views a user
An `ADMIN` SHALL fetch any user, active or not, with `GET /users/{id}`. An unknown id MUST return `404` with error code `USER_NOT_FOUND`.

#### Scenario: Unknown user
- **GIVEN** an authenticated ADMIN
- **WHEN** the ADMIN calls `GET /users/999999` and no such user exists
- **THEN** the response status is `404`
- **AND** the error code is `USER_NOT_FOUND`

### Requirement: Current user profile
Any authenticated user SHALL read their own account with `GET /users/me`, which returns the same user representation as `GET /users/{id}`.

#### Scenario: Client reads own profile
- **GIVEN** an authenticated CLIENT with email `client@example.com`
- **WHEN** the CLIENT calls `GET /users/me`
- **THEN** the response status is `200`
- **AND** the body has `email` `client@example.com` and `role` `CLIENT`

### Requirement: Admin activates and deactivates users
An `ADMIN` SHALL change a user's status with `PATCH /users/{id}` and body `{"active": <boolean>}`, and the system MUST respond `200` with the updated user. Setting the current value again MUST succeed without other effect. Users SHALL NOT be deleted; no endpoint removes a user.

#### Scenario: Deactivate an agent
- **GIVEN** an authenticated ADMIN and an active AGENT
- **WHEN** the ADMIN sends `PATCH /users/{agentId}` with `{"active": false}`
- **THEN** the response status is `200` and the body has `active` `false`
- **AND** the AGENT can no longer log in

#### Scenario: Reactivate a user
- **GIVEN** an authenticated ADMIN and a deactivated CLIENT
- **WHEN** the ADMIN sends `PATCH /users/{clientId}` with `{"active": true}`
- **THEN** the response status is `200` and the body has `active` `true`
- **AND** the CLIENT can log in again

#### Scenario: Missing active field
- **GIVEN** an authenticated ADMIN
- **WHEN** the ADMIN sends `PATCH /users/{id}` with `{}`
- **THEN** the response status is `400`
- **AND** the field errors include `active`

#### Scenario: Unknown user
- **GIVEN** an authenticated ADMIN
- **WHEN** the ADMIN sends `PATCH /users/999999` with `{"active": false}` and no such user exists
- **THEN** the response status is `404`

### Requirement: Admins cannot deactivate themselves
The system MUST reject a request in which an `ADMIN` deactivates their own account with `409` and error code `USER_SELF_DEACTIVATION`, leaving the account active.

#### Scenario: Admin deactivates self
- **GIVEN** an authenticated ADMIN
- **WHEN** the ADMIN sends `PATCH /users/{ownId}` with `{"active": false}`
- **THEN** the response status is `409`
- **AND** the error code is `USER_SELF_DEACTIVATION`
- **AND** the ADMIN remains active
