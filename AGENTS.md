# Agents & Developer Guide — project-seed

> This document serves as the primary reference for **AI coding agents** (GitHub Copilot, Cursor, Cline, etc.) and **human developers** working in this mono-repo. Read this file in full before making any changes.

---

## Table of Contents

- [Project Overview](#project-overview)
- [Architecture — Vertical Slices with Pure Domain](#architecture--vertical-slices-with-pure-domain)
- [Build System](#build-system)
- [Dependency Management](#dependency-management)
- [Code Quality & Linting](#code-quality--linting)
- [Testing Strategy](#testing-strategy)
- [Observability](#observability)
- [Containerization & Deployment](#containerization--deployment)
- [Conventions](#conventions)
- [Common Tasks](#common-tasks)

---

## Project Overview

| Property          | Value                                              |
|-------------------|----------------------------------------------------|
| **Language**      | Java 25                                            |
| **Framework**     | Spring Boot 4.1.x                                  |
| **Build tool**    | Gradle (Groovy DSL)                                |
| **Architecture**  | Vertical slices + pure domain model (see [ADR-0002](docs/adr/0002-pragmatic-vertical-slice-architecture.md)) |
| **API styles**    | REST + Event-driven (Pub/Sub)                      |


---

## Architecture — Vertical Slices with Pure Domain

Every micro-service is organized by **feature**, not by layer. The domain model is framework-free, and external dependencies are accessed through outbound port interfaces.

```
com.projectseed.<service>/
├── model/                          # Domain entities, value objects, enums — NO framework annotations
│
├── <feature>/                      # One package per feature / use-case
│   ├── <Feature>Service.java       # Business logic
│   ├── <Feature>Controller.java    # REST endpoint
│   ├── <Feature>Request.java       # Request DTO (record)
│   ├── <Feature>Response.java      # Response DTO (record)
│   └── <Feature>Mapper.java        # MapStruct mapper (DTO ↔ domain)
│
├── port/                           # Outbound port interfaces (repository, gateway, publisher)
│
├── persistence/                    # Outbound adapter — JPA entities, Spring Data repositories, mappers
│
├── messaging/                      # Pub/Sub publishers and subscribers
│
├── exception/                      # Domain-specific exceptions
│
└── config/                         # Spring @Configuration classes & bean wiring
```

### Architecture Rules (enforced by ArchUnit)

| Rule | Description |
|------|-------------|
| **Domain model purity** | `model` package must NOT import Spring, JPA, or any framework classes |
| **Port direction** | Feature services depend on outbound port interfaces, never on adapter implementations directly |
| **No framework in model** | Domain model classes must not be annotated with JPA/Spring annotations |

### Key Principles

- **Feature packages are self-contained**: controller, service, DTOs, and mapper for a feature live together.
- **Domain model is framework-free**: plain Java objects in `model/`. JPA entities live in `persistence/` and are mapped to/from domain models.
- **Outbound ports are interfaces**: repository and gateway contracts live in `port/`. Implementations live in `persistence/` or `messaging/`.
- **No inbound port interfaces by default**: controllers call services directly. Introduce an inbound port interface only when multiple adapters (e.g., REST + Pub/Sub) invoke the same use-case.
- **DTOs are feature concerns**: request/response records live in the feature package. They never leak into the domain model.

---

## Build System

- **Gradle** with **Groovy DSL** (`.gradle` files, not `.gradle.kts`)
- Root `build.gradle` holds shared configuration (Java toolchain, common dependencies, plugin application)
- Each service and shared module has its own `build.gradle`

### Key Gradle Plugins

| Plugin | Purpose |
|--------|---------|
| `org.springframework.boot` | Spring Boot application packaging |
| `io.spring.dependency-management` | BOM-based dependency management |
| `com.diffplug.spotless` | Code formatting & linting |
| `com.autonomousapps.build-health` | Dependency analysis — detects unused/misused deps |
| `nl.littlerobots.version-catalog-update` | Keeps `libs.versions.toml` up to date |
| `com.google.cloud.tools.jib` | Container image building (no Dockerfile required) |
---

## Dependency Management

- All dependency versions are centralized in **`gradle/libs.versions.toml`** (Gradle version catalog).
- All services and shared modules reference the same catalog.
- **Do NOT hardcode versions** in `build.gradle` files — always use the version catalog alias.
- Use `./gradlew versionCatalogUpdate` to check for newer versions.
- Use `./gradlew buildHealth` to detect unused dependencies or dependencies declared in the wrong configuration (e.g., `implementation` vs `runtimeOnly`).

---

## Code Quality & Linting

### Spotless

- Spotless enforces consistent code formatting across the entire repo.
- Run `./gradlew spotlessApply` before committing.

### Build Health (Dependency Analysis)

- The `autonomousapps.build-health` plugin analyzes dependency usage.
- Run `./gradlew buildHealth` to get a report of:
  - Unused dependencies (remove them)
  - Dependencies used but not declared (add them)
  - Dependencies on wrong configuration (fix `implementation` vs `api` vs `runtimeOnly`)

---

## Testing Strategy

All services use **JUnit 5** as the test framework. Tests live under `src/test/` in each service module.

### Test Libraries

| Library | Purpose |
|---------|---------|
| **JUnit 5** | Test framework |
| **AssertJ** | Fluent assertions |
| **Mockito** | Mocking in unit tests |
| **Testcontainers** | Real PostgreSQL / Pub/Sub emulator in integration tests |
| **WireMock** | Stubbing external HTTP services |
| **Cucumber** | BDD acceptance tests |
| **ArchUnit** | Architecture rule enforcement |
| **Instancio** | Test data generation |

### Test Classification

| Type | Location | Scope | Infra |
|------|----------|-------|-------|
| **Unit tests** | `src/test/.../<feature>/` | Services, mappers, pure logic | None — no Spring context |
| **Integration tests** | `src/test/.../integration/` | Full Spring context with real infra | Testcontainers (PostgreSQL, Pub/Sub emulator) |
| **Architecture tests** | `src/test/.../architecture/` | ArchUnit rules for domain purity | None |
| **BDD tests** | `src/test/.../bdd/` | Cucumber feature files + step definitions | As needed |

### Testing Conventions

- **Unit tests must not start a Spring context.** Instantiate services manually, inject mocked outbound ports.
- **Integration tests** use `@SpringBootTest` + Testcontainers. Use `@Testcontainers` and `@Container` annotations.
- **Test naming**: use descriptive method names — `shouldReturnOrder_whenOrderExists()`, not `test1()`.
- **One assertion concept per test** — prefer multiple small tests over one giant test.
- Shared test utilities (builders, fakes, mothers) go in `shared/test-fixtures/`.

---

## Observability

| Concern | Tool |
|---------|------|
| **Logging** | SLF4J (via Spring Boot's Logback) |
| **Metrics** | Micrometer (auto-configured by Spring Boot Actuator) |

- Use SLF4J's `LoggerFactory.getLogger(ClassName.class)` pattern.
- Do NOT use `System.out.println` for logging.
- Use structured log messages with key-value pairs where appropriate.
- Micrometer metrics are auto-exposed via Spring Boot Actuator endpoints.

---

## Containerization & Deployment

### Container Images

- Built with **Jib** Gradle plugin (no Dockerfile needed).
- Run `./gradlew :<service-name>:jibDockerBuild` to build a local Docker image.

## Conventions

> Detailed coding conventions are maintained in **[CONVENTIONS.md](./docs/conventions/CONVENTIONS.md)**.
>
> That file covers: naming conventions, error handling patterns, commit message format, branching strategy, DTO/record usage, dependency injection style, and more.
>
> **Always consult `CONVENTIONS.md` before writing or reviewing code.**

---

## Common Tasks

### Adding a new REST endpoint

1. Create a feature package under the service: `<feature>/`.
2. Add the service class with business logic (e.g., `CreateOrderService`).
3. If the service needs external data, define an outbound port interface in `port/`.
4. Implement the outbound port in `persistence/` or `messaging/`.
5. Add the controller, request/response records, and MapStruct mapper in the feature package.
6. Wire beans in `config/` using `@Configuration` + `@Bean`.
7. Write tests: unit test for the service, integration test end-to-end.

### Adding a new Pub/Sub consumer

1. Create a feature package (or add to an existing one if it belongs to the same feature).
2. Implement the service with business logic.
3. Create the Pub/Sub subscriber in the feature package or `messaging/`.
4. The subscriber maps the message to a domain command and calls the service.

### Adding a new Pub/Sub publisher

1. Define the outbound port interface in `port/` (e.g., `OrderEventPublisher`).
2. Implement the adapter in `messaging/` using Spring Cloud GCP Pub/Sub.
3. The service calls the outbound port — it doesn't know about Pub/Sub.

### Adding a shared utility

1. Add the class to `shared/common/`.
2. Keep it business-agnostic — no domain logic in shared modules.
3. Services depend on shared modules, never the reverse.

### Adding a new service

1. Create a new directory at root level: `<service-name>/`.
2. Add a `build.gradle` applying the same plugins as existing services.
3. Include it in `settings.gradle`.
4. Follow the vertical-slice package structure defined above.
5. Add a Helm chart under `helm/<service-name>/`.
6. Add CI workflow entries.
