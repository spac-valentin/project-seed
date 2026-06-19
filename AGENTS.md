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
ro.vspac.<service>/
├── <Service>Application.java       # Spring Boot entrypoint (@SpringBootApplication)
│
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

> Rules of engagement: never hardcode a version in `build.gradle`. Add the alias to `gradle/libs.versions.toml`, then reference it as `libs.<alias>`. Hardcoded versions are blocked by `./gradlew checkGradleVersions` (run automatically by `scripts/lint.sh`).

| Action | Command |
|--------|---------|
| Check for newer versions | `./gradlew versionCatalogUpdate` |
| Detect unused or misconfigured deps | `./gradlew buildHealth` |
| Reject hardcoded versions | `./gradlew checkGradleVersions` |
| Regenerate lock files | `./gradlew :<subproject>:dependencies --write-locks` |

---

## Code Quality & Linting

| Tool | Command | What it does |
|------|---------|-------------|
| **Spotless** | `./gradlew spotlessApply` | Auto-format code (Google Java Format) |
| **Checkstyle** | `./gradlew checkstyleMain` | Convention checks (banned annotations, imports) — config in `config/checkstyle/` |
| **ArchUnit** | runs with `./gradlew test` | Architecture rule enforcement — template in `config/archunit/` |
| **Build Health** | `./gradlew buildHealth` | Detect unused/misconfigured dependencies |
| **Version check** | `./gradlew checkGradleVersions` | Detect hardcoded versions in `build.gradle` |
| **All checks** | `scripts/lint.sh` | Runs Spotless + Checkstyle + version check |

### Git Hooks

- Run `./gradlew installGitHooks` to activate hooks in `.githooks/`.
- **commit-msg**: validates Conventional Commits format.

---

## Testing Strategy

Tests live under `src/test/` in each service module. For test libraries, classification, structure, and conventions see [CODING.md § Testing](./docs/conventions/CODING.md#testing).

## Observability

- **Logging**: SLF4J — see [CODING.md § Logging](./docs/conventions/CODING.md#logging) for conventions.
- **Metrics**: Micrometer (auto-configured by Spring Boot Actuator).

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
