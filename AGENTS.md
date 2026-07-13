# Agents & Developer Guide — project-seed

> This document serves as the primary reference for **AI coding agents** and **human developers** working in this mono-repo. Claude Code `gem-*` subagents also receive glob-scoped rules from [.claude/rules/](.claude/rules/) loaded automatically when working with a matching file. Read this file in full before making any changes.

> **Context hygiene for AI agents:** For codebase discovery during implementation (finding existing feature packages, scanning port interfaces, locating entity classes, etc.), prefer spawning the `Explore` subagent rather than running grep/read inline. The raw output stays out of the main context window; only the summary returns.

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

### Services

| Service           | Module path        | Purpose                                  |
|--------------------|---------------------|-------------------------------------------|

---

## Architecture — Vertical Slices with Pure Domain

Every micro-service is organized by **feature**, not by layer. The domain model is framework-free, and external dependencies are accessed through outbound port interfaces.

Package naming: hyphens are dropped and words concatenated — `account-service` → `ro.vspac.accountservice`, `order-service` → `ro.vspac.orderservice`.

```
<module>/src/main/java/ro/vspac/<service>/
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
├── port/                           # Outbound port interfaces (repository, gateway, publisher) — must end in Port
│
├── persistence/                    # Outbound adapter — JPA entities, Spring Data repositories, mappers
│
├── messaging/                      # Pub/Sub publishers and subscribers
│
├── exception/                      # Domain-specific exceptions and @ControllerAdvice
│
└── config/                         # Spring @Configuration classes & bean wiring only
```

### Architecture Rules (enforced by ArchUnit)

Enforced architecture rules: see [.claude/rules/domain-model.md](.claude/rules/domain-model.md), [.claude/rules/feature-services-and-ports.md](.claude/rules/feature-services-and-ports.md), and [config/archunit/ConventionArchTest.java.template](config/archunit/ConventionArchTest.java.template).

### Key Principles

- **Feature packages are self-contained**: controller, service, DTOs, and mapper for a feature live together.
- **Domain model is framework-free**: plain Java objects in `model/`. JPA entities live in `persistence/` and are mapped to/from domain models.
- **Outbound ports are interfaces**: repository and gateway contracts live in `port/`. Implementations live in `persistence/` or `messaging/`.
- **No inbound port interfaces by default**: controllers call services directly. Introduce an inbound port interface only when multiple adapters (e.g., REST + Pub/Sub) invoke the same use-case.
- **DTOs are feature concerns**: request/response records live in the feature package. They never leak into the domain model.

### Shared Modules

| Module | Path | Purpose |
|--------|------|---------|
| `shared/common` | `shared/common/` | Business-agnostic utilities only. No domain logic. Services depend on it, never the reverse. |
| `shared/test-fixtures` | `shared/test-fixtures/` | Shared test utilities (builders, fakes, object mothers, Testcontainers helpers). |

- Depend on `shared/test-fixtures` with: `testImplementation(testFixtures(project(':shared:test-fixtures')))`.
- `shared/test-fixtures` may depend on `shared/common` but not on any service module.
- A `shared/<name>` module is invisible to Gradle until it has a `build.gradle` and is registered in `settings.gradle` (`include 'shared:<name>'`).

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

> Rules of engagement: see [.claude/rules/build-gradle.md](.claude/rules/build-gradle.md).

| Action | Command |
|--------|---------|
| Check for newer versions | `./gradlew versionCatalogUpdate` |
| Detect unused or misconfigured deps | `./gradlew buildHealth` |
| Reject hardcoded versions | `./gradlew checkGradleVersions` |
| Regenerate lock files | `./gradlew :<subproject>:dependencies --write-locks` |

---

## Code Quality & Linting
One `./gradlew lintAll` invocation (Spotless check, Checkstyle, PMD, Forbidden-APIs, Modernizer, SpotBugs, ErrorProne+NullAway, ArchUnit, Build Health) + version check. Wired as a `Stop` hook ([.claude/settings.json](.claude/settings.json)) — fires on every session stop.

### Git Hooks

- Run `./gradlew installGitHooks` to activate hooks in `.githooks/`.
- **commit-msg**: validates Conventional Commits format.

---

## Testing Strategy

Tests live under `src/test/` in each service module; ArchUnit convention tests live under `src/archTest/` (own source set, run via `./gradlew <service>:archTest`). Line coverage below 70% fails `./gradlew check`. For test libraries, classification, structure, and conventions see [.claude/rules/tests.md](.claude/rules/tests.md).

## Observability

- **Logging**: SLF4J — see [.claude/rules/java-general.md](.claude/rules/java-general.md) for conventions.
- **Metrics**: Micrometer (auto-configured by Spring Boot Actuator).

---