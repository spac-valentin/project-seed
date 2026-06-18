# Agents & Developer Guide — project-seed

> This document serves as the primary reference for **AI coding agents** (GitHub Copilot, Cursor, Cline, etc.) and **human developers** working in this mono-repo. Read this file in full before making any changes.

---

## Table of Contents

- [Project Overview](#project-overview)
- [Repository Structure](#repository-structure)
- [Architecture — Ports & Adapters (Hexagonal)](#architecture--ports--adapters-hexagonal)
- [Build System](#build-system)
- [Dependency Management](#dependency-management)
- [Code Quality & Linting](#code-quality--linting)
- [Testing Strategy](#testing-strategy)
- [Observability](#observability)
- [Containerization & Deployment](#containerization--deployment)
- [CI/CD](#cicd)
- [Conventions](#conventions)
- [Common Tasks](#common-tasks)

---

## Project Overview

| Property          | Value                                           |
|-------------------|--------------------------------------------------|
| **Repo name**     | `project-seed`                                   |
| **Language**      | Java 25                                          |
| **Framework**     | Spring Boot 4.1.x                                |
| **Build tool**    | Gradle (Groovy DSL)                              |
| **Architecture**  | Ports & Adapters (Hexagonal), enforced by ArchUnit |
| **Services**      | 3 micro-services (see below)                     |
| **Datastores**    | PostgreSQL, Google Cloud Pub/Sub                 |
| **API styles**    | REST + Event-driven (Pub/Sub)                    |

### Micro-services

| Service         | Description                         |
|-----------------|-------------------------------------|
| `order-service` | *(placeholder — manages orders)*    |
| `inventory-service` | *(placeholder — manages inventory)* |
| `notification-service` | *(placeholder — manages notifications)* |

---

## Repository Structure

```
project-seed/
├── settings.gradle                      # Root settings — includes all modules
├── build.gradle                         # Root build file — shared config
├── gradle/
│   └── libs.versions.toml               # Shared version catalog
├── gradle.properties
├── gradlew / gradlew.bat
│
├── shared/
│   ├── common/                          # Business-agnostic utilities & error handling
│   │   ├── build.gradle
│   │   └── src/
│   └── test-fixtures/                   # Shared test fixtures (builders, fakes, helpers)
│       ├── build.gradle
│       └── src/
│
├── order-service/
│   ├── build.gradle
│   └── src/
│       ├── main/java/com/projectseed/order/
│       ├── main/resources/
│       └── test/
│
├── inventory-service/
│   ├── build.gradle
│   └── src/
│       ├── main/java/com/projectseed/inventory/
│       ├── main/resources/
│       └── test/
│
├── notification-service/
│   ├── build.gradle
│   └── src/
│       ├── main/java/com/projectseed/notification/
│       ├── main/resources/
│       └── test/
│
├── helm/
│   ├── order-service/
│   ├── inventory-service/
│   └── notification-service/
│
├── .github/
│   └── workflows/
│
├── agents.md                            # ← You are here
├── CONVENTIONS.md                       # Coding conventions (referenced below)
└── README.md
```

---

## Architecture — Ports & Adapters (Hexagonal)

Every micro-service follows **Ports & Adapters** (Hexagonal Architecture). The package structure inside each service is:

```
com.projectseed.<service>/
├── domain/                     # Core business logic — NO framework dependencies
│   ├── model/                  # Domain entities, value objects, enums
│   ├── port/
│   │   ├── in/                 # Inbound ports (use-case interfaces)
│   │   └── out/                # Outbound ports (repository/gateway interfaces)
│   ├── service/                # Domain services implementing inbound ports
│   └── exception/              # Domain-specific exceptions
│
├── adapter/
│   ├── in/
│   │   ├── web/                # REST controllers (inbound adapter)
│   │   │   ├── dto/            # Request/Response DTOs
│   │   │   └── mapper/         # DTO ↔ Domain mappers
│   │   └── messaging/          # Pub/Sub subscribers (inbound adapter)
│   │
│   └── out/
│       ├── persistence/        # JPA/JDBC repositories (outbound adapter)
│       │   ├── entity/         # JPA entities
│       │   ├── mapper/         # Entity ↔ Domain mappers
│       │   └── repository/     # Spring Data repositories
│       └── messaging/          # Pub/Sub publishers (outbound adapter)
│
└── config/                     # Spring configuration & bean wiring
```

### Architecture Rules (enforced by ArchUnit)

These rules are enforced at build time via ArchUnit tests. **Do not violate them.**

| Rule | Description |
|------|-------------|
| **Domain independence** | `domain` package must NOT depend on `adapter` or `config` packages |
| **Domain purity** | `domain` package must NOT import Spring Framework classes |
| **Adapter isolation** | Adapters must NOT depend on each other (e.g., `adapter.in.web` must not import `adapter.out.persistence`) |
| **Port direction** | Inbound adapters depend on inbound ports only; outbound adapters implement outbound ports only |
| **No framework in domain** | Domain model classes must not be annotated with JPA/Spring annotations |

### Key Principles

- **Dependency rule**: Dependencies always point inward — adapters → ports → domain.
- **Domain model is framework-free**: Use plain Java objects in `domain.model`. JPA entities live in `adapter.out.persistence.entity` and are mapped to/from domain models.
- **Ports are interfaces**: All ports (`port.in`, `port.out`) are Java interfaces. Domain services implement inbound ports. Outbound adapters implement outbound ports.
- **DTOs are adapter concerns**: REST DTOs live in `adapter.in.web.dto`. They never leak into the domain.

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

### Useful Gradle Commands

```bash
# Build everything
./gradlew build

# Build a single service
./gradlew :order-service:build

# Run a single service locally
./gradlew :order-service:bootRun

# Check code formatting
./gradlew spotlessCheck

# Apply code formatting
./gradlew spotlessApply

# Dependency analysis (build health)
./gradlew buildHealth

# Update version catalog
./gradlew versionCatalogUpdate

# Run all tests
./gradlew test

# Run tests for a single service
./gradlew :order-service:test
```

---

## Dependency Management

- All dependency versions are centralized in **`gradle/libs.versions.toml`** (Gradle version catalog).
- All 3 services and shared modules reference the same catalog.
- **Do NOT hardcode versions** in `build.gradle` files — always use the version catalog alias.
- Use `./gradlew versionCatalogUpdate` to check for newer versions.
- Use `./gradlew buildHealth` to detect unused dependencies or dependencies declared in the wrong configuration (e.g., `implementation` vs `runtimeOnly`).

---

## Code Quality & Linting

### Spotless

- Spotless enforces consistent code formatting across the entire repo.
- Run `./gradlew spotlessApply` before committing.
- CI will fail on `./gradlew spotlessCheck` violations.
- Spotless configuration is in the root `build.gradle`.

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

### Test Classification

| Type | Location | Scope | Infra |
|------|----------|-------|-------|
| **Unit tests** | `src/test/.../domain/` | Domain services, mappers, pure logic | None — no Spring context |
| **Adapter unit tests** | `src/test/.../adapter/` | Individual adapters with mocked ports | Mockito |
| **Integration tests** | `src/test/.../integration/` | Full Spring context with real infra | Testcontainers (PostgreSQL, Pub/Sub emulator) |
| **Architecture tests** | `src/test/.../architecture/` | ArchUnit rules for hexagonal enforcement | None |
| **BDD tests** | `src/test/.../bdd/` | Cucumber feature files + step definitions | As needed |

### Testing Conventions

- **Domain tests must not start a Spring context.** Instantiate domain services manually, inject mocked outbound ports.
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
- Run `./gradlew :order-service:jibDockerBuild` to build a local Docker image.
- Run `./gradlew :order-service:jib` to build and push to a remote registry.

### Kubernetes & Helm

- Each service has a Helm chart under `helm/<service-name>/`.
- **Target clusters**:
  - **Local development**: Docker Desktop with Kubernetes enabled
  - **Production**: Google Kubernetes Engine (GKE)
- Helm values are environment-specific — use `values.yaml` for defaults and `values-<env>.yaml` for overrides.

### Local Development with Docker Desktop K8s

```bash
# Build local images for all services
./gradlew jibDockerBuild

# Install/upgrade a service via Helm
helm upgrade --install order-service ./helm/order-service -f ./helm/order-service/values.yaml
```

---

## CI/CD

- **GitHub Actions** — workflows live in `.github/workflows/`.
- Every PR triggers: `spotlessCheck` → `build` → `test` → `buildHealth`.
- Merges to `main` trigger: build → Jib push → Helm deploy.

---

## Conventions

> Detailed coding conventions are maintained in **[CONVENTIONS.md](./CONVENTIONS.md)**.
>
> That file covers: naming conventions, error handling patterns, commit message format, branching strategy, DTO/record usage, dependency injection style, and more.
>
> **Always consult `CONVENTIONS.md` before writing or reviewing code.**

---

## Common Tasks

### Adding a new REST endpoint

1. Define the use-case interface in `domain/port/in/` (e.g., `CreateOrderUseCase`).
2. Implement the use-case in `domain/service/` (e.g., `CreateOrderService`).
3. If the use-case needs external data, define an outbound port in `domain/port/out/`.
4. Implement the outbound port adapter in `adapter/out/persistence/` or `adapter/out/messaging/`.
5. Create the REST controller in `adapter/in/web/`, mapping DTOs to domain objects.
6. Wire everything in `config/` using Spring `@Configuration` + `@Bean` if needed.
7. Write tests: unit test for domain service, adapter test for controller, integration test end-to-end.

### Adding a new Pub/Sub consumer

1. Define the inbound port in `domain/port/in/`.
2. Implement the domain service.
3. Create the Pub/Sub subscriber adapter in `adapter/in/messaging/`.
4. The subscriber receives the message, maps it to a domain command, and calls the inbound port.

### Adding a new Pub/Sub publisher

1. Define the outbound port in `domain/port/out/` (e.g., `OrderEventPublisher`).
2. Implement the adapter in `adapter/out/messaging/` using Spring Cloud GCP Pub/Sub.
3. The domain service calls the outbound port — it doesn't know about Pub/Sub.

### Adding a shared utility

1. Add the class to `shared/common/`.
2. Keep it business-agnostic — no domain logic in shared modules.
3. Services depend on shared modules, never the reverse.

### Adding a new service

1. Create a new directory at root level: `<service-name>/`.
2. Add a `build.gradle` applying the same plugins as existing services.
3. Include it in `settings.gradle`.
4. Follow the hexagonal package structure defined above.
5. Add a Helm chart under `helm/<service-name>/`.
6. Add CI workflow entries.

