# Proposal

## Why

The helpdesk API has no notion of who is calling it, so no later feature (tickets, assignment, the admin dashboard) can enforce who may do what. This change adds the identity foundation first: users with one of three roles, stateless token authentication, and admin-only user management. It is the first of three planned changes (followed by `add-ticket-lifecycle` and `add-admin-dashboard`).

## What Changes

- Add a `User` model with a single role (`CLIENT`, `AGENT` or `ADMIN`), a unique email used as the login identifier, a BCrypt-hashed password, an `active` flag and audit timestamps.
- Add `POST /auth/login`, which exchanges email and password for a signed, stateless JWT access token with a configurable lifetime. The token is returned in the JSON body and also set as an `HttpOnly` auth cookie (`Secure`, `SameSite=Lax`, lifetime equal to the token's). Browsers rely on the cookie, so frontend JavaScript never handles the token. Non-browser clients (Postman, tests) send it as `Authorization: Bearer <token>`. When both are present, the header wins.
- Add `POST /auth/logout`, which clears the auth cookie. It does not revoke the token: a copied token stays valid until it expires or the user is deactivated.
- Target deployment: the frontend at `app.<domain>` and the API at `api.<domain>` (the same site, so the cookie works in every browser), or `localhost` in development. Allow the configured frontend origins through CORS with credentials, and protect against CSRF with `SameSite=Lax` plus a check that rejects state-changing requests from an `Origin` not on the allowed list.
- Require authentication on every endpoint except `POST /auth/login` and `POST /auth/logout`. On each authenticated request, the caller's account is looked up and rejected if it no longer exists or is deactivated, so deactivation also invalidates tokens already issued.
- Add admin-only user management: create `CLIENT` and `AGENT` users, list users with pagination and filters, view a user, and activate or deactivate a user through `PATCH /users/{id}`. There is no public sign-up and users are never hard-deleted.
- Add `GET /users/me` so any signed-in user can read their own profile.
- Seed an initial `ADMIN` at startup from `ADMIN_EMAIL` / `ADMIN_PASSWORD` (read from `.env` through the existing `spring.config.import`) when no `ADMIN` exists yet. Add `JWT_SECRET` and `JWT_EXPIRATION` settings. Document all new variables in `.env.example` and the README configuration table.
- Add the shared API plumbing these endpoints need: one `@RestControllerAdvice`, a domain exception with a client-safe flag, a JSON error body, and `en`/`es` message bundles for every client-facing message.
- Prepare an extension point in the deactivation flow so that `add-ticket-lifecycle` can return a deactivated agent's open tickets to the `NEW` queue. No ticket behavior is defined here.

Out of scope: tickets, comments, activity timeline, dashboard, auto-close job, priority, category, email notifications, refresh tokens, token revocation lists (logout only clears the cookie), Spring's CSRF token, self sign-up and password reset.

## Capabilities

### New Capabilities

- `user-auth`: Authenticating users with email and password, issuing stateless access tokens (as a JSON body and an `HttpOnly` cookie), logout, CORS and `Origin`-based CSRF protection, and enforcing authentication (including the per-request active-account check) on every protected endpoint.
- `user-management`: The user model and its lifecycle: admin bootstrap, admin-only creation of users, listing and viewing users, reading one's own profile, and activation or deactivation.

### Modified Capabilities

None. `openspec/specs/` is empty.

## Impact

- **Code**: new `controllers/`, `services/`, `managers/`, `repositories/`, entity, DTO, security configuration, exception handling and i18n bundle files under `src/main/java/com/isidrosantiago/helpdesk/` and `src/main/resources/`.
- **APIs**: new `POST /auth/login`, `POST /auth/logout`, `GET /users`, `POST /users`, `GET /users/{id}`, `PATCH /users/{id}`, `GET /users/me`. All other paths now return `401` without a valid token.
- **Dependencies**: add `spring-boot-starter-security-oauth2-resource-server` (the Spring Boot 4 name of the resource-server starter; JWT encoding and decoding through Nimbus). Spring Security, JPA and Validation are already present.
- **Configuration**: new variables `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `JWT_SECRET`, `JWT_EXPIRATION`, `CORS_ALLOWED_ORIGINS`, `AUTH_COOKIE_DOMAIN`, `AUTH_COOKIE_SECURE`; `.env.example` and the README configuration table must list them.
- **Database**: one new table (`users`) created by Hibernate `ddl-auto=update`, with a unique index on the normalized email. No existing tables are changed.
- **Tests**: `HelpdeskApiApplicationTests` and Testcontainers-based integration tests must provide the new required settings (JWT secret and admin credentials).

## Rollback Plan

The change only adds a new table and new endpoints, so no existing data is at risk.

1. Revert the change's commits (code, dependency, configuration and docs).
2. On any database where the application already ran, drop the new table manually, because `ddl-auto=update` never drops tables: `DROP TABLE IF EXISTS users;`.
3. Remove `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `JWT_SECRET`, `JWT_EXPIRATION`, `CORS_ALLOWED_ORIGINS`, `AUTH_COOKIE_DOMAIN` and `AUTH_COOKIE_SECURE` from local `.env` files (optional; unused values are harmless).

Tokens issued before the rollback simply stop being accepted, because the endpoints that read them are gone.
