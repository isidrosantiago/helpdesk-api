# Helpdesk API

A REST API for a helpdesk ticketing system, built with Spring Boot and PostgreSQL.

> Work in progress: authentication and user management are in place; tickets come next.

## Tech stack

- Java 17, Spring Boot 4.2, Maven (wrapper included)
- Spring Web MVC (JSON only), Spring Data JPA, Spring Security, Bean Validation
- PostgreSQL 17, schema managed by Hibernate `ddl-auto`
- Lombok
- JUnit 6, Mockito, AssertJ, Testcontainers
- Spotless with google-java-format

## Architecture

Requests flow through four layers:

```
Controller -> Service -> Manager -> Repository
```

- **Controllers** handle HTTP, request validation and responses.
- **Services** orchestrate managers and map entities to DTOs.
- **Managers** hold the business logic.
- **Repositories** are Spring Data JPA interfaces.

Client-facing messages are available in English and Spanish.

## Requirements

- JDK 17 or newer
- Docker (Docker Desktop on Windows and macOS)

Maven does not need to be installed: use `./mvnw` (or `mvnw.cmd` on Windows).

## Getting started

1. Create your local settings file:

   ```bash
   cp .env.example .env
   ```

   Then set `POSTGRES_PASSWORD`, `JWT_SECRET` and `ADMIN_PASSWORD` in `.env`. The file is ignored by
   Git. Generate a secret with `openssl rand -base64 48`.

2. Start PostgreSQL:

   ```bash
   docker compose up -d
   ```

3. Run the API:

   ```bash
   ./mvnw spring-boot:run
   ```

   Run it from the project root, where `.env` lives. The API listens on `http://localhost:8080`.

Stop the database with `docker compose down`. Add `-v` to also delete its data.

### Run without a local database

This starts the API against a throwaway PostgreSQL container created by Testcontainers:

```bash
./mvnw spring-boot:test-run
```

## Configuration

Settings are read from `.env` (see `.env.example`):

| Variable | Default | Description |
|---|---|---|
| `POSTGRES_HOST` | `localhost` | Database host |
| `POSTGRES_PORT` | `5432` | Database port |
| `POSTGRES_DB` | `helpdesk` | Database name |
| `POSTGRES_USER` | `helpdesk` | Database user |
| `POSTGRES_PASSWORD` | (none) | Database password |
| `JWT_SECRET` | (none) | Required. Secret used to sign access tokens, at least 32 characters. The application does not start without it. |
| `JWT_EXPIRATION` | `1h` | Access token lifetime, for example `30m` or `2h`. At least 1 second; the application does not start with a shorter value |
| `ADMIN_EMAIL` | (none) | Email of the first administrator. Required only on the first start (when no `ADMIN` exists) |
| `ADMIN_PASSWORD` | (none) | Password of the first administrator, at least 8 characters and at most 72 bytes in UTF-8. Required only on the first start |
| `ADMIN_NAME` | `Administrator` | Name of the first administrator |
| `CORS_ALLOWED_ORIGINS` | (empty) | Comma-separated exact frontend origins allowed to call the API from a browser, for example `http://localhost:5173`. Compared ignoring case and a trailing slash. Empty means browsers cannot make `POST`, `PUT`, `PATCH` or `DELETE` calls, so list the frontend origin even when it is served from the same host |
| `AUTH_COOKIE_DOMAIN` | (empty) | Domain of the auth cookie. Empty gives a host-only cookie (recommended) |
| `AUTH_COOKIE_SECURE` | `true` | Adds the `Secure` attribute to the auth cookie. Set `false` only for plain-HTTP local development |

## Authentication

Every endpoint except `POST /auth/login` and `POST /auth/logout` requires an access token. There is no
sign-up: an administrator creates the accounts.

### Logging in

```bash
curl -i -X POST http://localhost:8080/auth/login   -H 'Content-Type: application/json'   -d '{"email": "admin@example.com", "password": "..."}'
```

The response is `200` with `{"accessToken": "...", "tokenType": "Bearer", "expiresIn": 3600}` and a
`Set-Cookie` header for `helpdesk_token`. The email is matched case-insensitively. Wrong password,
unknown email and deactivated account all return the same `401 AUTH_INVALID_CREDENTIALS`.

### Browsers: the `HttpOnly` cookie

The cookie is `HttpOnly`, `SameSite=Lax`, `Path=/` and `Secure` (unless `AUTH_COOKIE_SECURE=false`), and
lasts as long as the token. Browser frontends must call the API with `credentials: 'include'`:

```js
fetch('https://api.example.com/users/me', { credentials: 'include' });
```

Browser frontends should **ignore `accessToken` in the response body**: never read it, store it or put it
in `localStorage`. The cookie is what authenticates the browser, and JavaScript cannot read it.

The cookie works when the frontend and the API are on the same site, for example `app.example.com` and
`api.example.com` (or `localhost` in development). Different registrable domains (for example
`*.amplifyapp.com` and `*.onrender.com`) are not supported for cookies; use a custom domain.

### Other clients: the Bearer header

Postman, curl and scripts send the token from the response body:

```
Authorization: Bearer <accessToken>
```

If both the header and the cookie are present, the header wins. An invalid header is rejected even when
the cookie is valid.

### Logging out

`POST /auth/logout` always returns `204` and clears the cookie. It does not revoke the token: a copy of
it stays valid until it expires or its user is deactivated.

### CORS and CSRF

Only the origins in `CORS_ALLOWED_ORIGINS` may call the API from a browser (credentials allowed, no
wildcards). `POST`, `PUT`, `PATCH` and `DELETE` requests that carry an `Origin` header outside that
list, including login and logout, are rejected with `403 AUTH_ORIGIN_NOT_ALLOWED`. Together with
`SameSite=Lax` this protects cookie authentication against cross-site request forgery. Requests with no
`Origin` header (non-browser clients) are not affected. A frontend whose writes fail with this error
usually has a missing or mistyped origin in `CORS_ALLOWED_ORIGINS`.

### Token lifetime and account state

Tokens last `JWT_EXPIRATION` (default one hour); there are no refresh tokens, so users log in again
afterwards. On every request the user's account is checked: a deactivated or removed user is rejected
immediately, even with an unexpired token, and works again if reactivated.

### First administrator

On startup, if no `ADMIN` user exists, the application creates one from `ADMIN_EMAIL` and
`ADMIN_PASSWORD` (and `ADMIN_NAME`). It fails to start, with a message naming the problem, if either is
missing or invalid or the email already belongs to another user. Once an administrator exists these
settings are ignored and can be removed from `.env`. The `ADMIN` role cannot be assigned through the API.

### Roles

Each user has one role: `CLIENT`, `AGENT` or `ADMIN`. A user calling an endpoint their role does not
allow gets `403 AUTH_FORBIDDEN`.

## API

| Method and path | Who | Description |
|---|---|---|
| `POST /auth/login` | Anyone | Exchange email and password for a token and the auth cookie |
| `POST /auth/logout` | Anyone | Clear the auth cookie |
| `GET /users/me` | Any signed-in user | Your own profile |
| `POST /users` | `ADMIN` | Create a `CLIENT` or `AGENT` user (`201` with a `Location` header) |
| `GET /users` | `ADMIN` | List users, newest first. Query: `role`, `active`, `page` (from 0), `size` (default 20, max 100) |
| `GET /users/{id}` | `ADMIN` | View a user |
| `PATCH /users/{id}` | `ADMIN` | Activate or deactivate a user with `{"active": true}` or `{"active": false}` |

Users are never deleted, and an administrator cannot deactivate their own account.

### Errors

Errors are JSON problem documents (`application/problem+json`) with `status`, `code`, `message`,
`timestamp` and, for validation failures, an `errors` list of `{field, message}`. The `message` is in
Spanish when `Accept-Language` prefers `es`, and in English otherwise.

## Testing

```bash
./mvnw test     # unit and integration tests
./mvnw verify   # tests plus the formatting check
```

Integration tests run against a real PostgreSQL 17 container through Testcontainers, so Docker must be running.

## Code formatting

Java code follows [google-java-format](https://github.com/google/google-java-format), enforced by Spotless.

```bash
./mvnw spotless:apply   # format all Java files
./mvnw spotless:check   # report formatting problems
```

A pre-commit hook in `.githooks/` formats staged Java files automatically. It is installed the first time you run any Maven command.

## License

[MIT](LICENSE)
