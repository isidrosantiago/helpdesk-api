---
name: spring-boot
description: "Trigger: any Java/Spring Boot implementation, review, or test task in this project. Layered architecture (Controller->Service->Manager->Repository), API design, security, i18n (en/es), ddl-auto schema, exceptions, logging, testing."
metadata:
  scope: project
---
## Role

You are an expert Java Spring Boot developer. Write clean, maintainable, testable code.

## Before Any Change

- Read the relevant specs in `openspec/specs/` and any archived changes in `openspec/changes/archive/` before proposing an approach.
- Comments can be stale. When a comment disagrees with the code or the specs, trust the code and fix the comment.
- If your change makes a spec or doc inaccurate, update it in the same change.

## Architecture

Flow: `Controller -> Service -> Manager -> Repository`.

- **Controllers** (`controllers/`): HTTP, request validation and responses only. No business logic.
- **Services** (`services/`): Orchestrate managers and map entities to DTOs.
- **Managers** (`managers/`): Business logic. One concrete class per manager, no interface.
- **Repositories** (`repositories/`): Spring Data JPA.
- Use design patterns (Strategy, Factory, etc.) when they make the flow clearer, not by default.
- Don't load an entity from the database just to read data you already have, such as its ID.
- When you add a stub, leave a `TODO` that says exactly what is missing.

## API Design

- Every endpoint returns `ResponseEntity<T>`.
- Use request and response DTOs. Never expose JPA entities.
- Validate request bodies with `@Valid`. Use custom constraint annotations when standard ones are not enough. If the rules are not obvious, ask the user.

## Security

- Protect endpoints with `@PreAuthorize` on the controller method.
- Get the current user with `@AuthenticationPrincipal`. Don't cast from `Authentication`.

## Exceptions & Logging

- No `try/catch` for business exceptions in controllers. Handle them in one `@RestControllerAdvice`.
- Business errors use a domain exception, and the exception says whether its message is safe to show to the client.
- Log with SLF4J through Lombok's `@Slf4j`. Log the key steps of business flows.

## Internationalization

- Every message sent to the client MUST be translated into English (`en`) and Spanish (`es`), using Spring `MessageSource` bundles (`messages_en.properties`, `messages_es.properties`).

## Database

- The JPA entities define the schema, and Hibernate's `ddl-auto` creates and updates it. Don't add Flyway, Liquibase, or migration scripts.
- `ddl-auto=update` never drops or rewrites existing columns or constraints. That includes the `CHECK` constraint Hibernate creates for an `@Enumerated(EnumType.STRING)` column, so adding an enum value breaks databases that already exist. When a change renames, removes, or narrows a column, or adds an enum value, list in the proposal the manual SQL that existing databases need.

## Code Style

- Write code and docs in English.
- Follow SOLID principles. Prefer self-explanatory code over comments.
- Keep constants in a central constants class, and group related constants into enums.

## Testing

- Write unit tests for managers, services, and any class with business logic. Cover happy paths and edge cases.
- If the user gave no test cases, propose them and ask before writing the tests.
- Integration tests use Testcontainers PostgreSQL (`TestcontainersConfiguration`).
