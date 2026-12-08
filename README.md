# Helpdesk API

A REST API for a helpdesk ticketing system, built with Spring Boot and PostgreSQL.

> Work in progress: the project skeleton is in place and features are being added.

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

   Then set `POSTGRES_PASSWORD` in `.env`. The file is ignored by Git.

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
