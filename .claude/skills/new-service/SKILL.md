---
name: new-service
description: >
  Scaffold a new Spring Boot microservice module with the vertical-slice package layout
  defined in ADR-0002, a build.gradle, ArchUnit convention test, application.yml,
  Application.java, and settings.gradle registration. Use this skill whenever the user
  wants to create a new service, add a microservice, scaffold a module, or says things
  like "new service", "create service", "scaffold service", "add microservice", or invokes
  /new-service. Also trigger when the user mentions adding a new bounded context or module
  to the project.
---

# New Service Scaffolding

This skill creates a new Spring Boot microservice by running `scripts/new-service.sh`.

## What the script does

1. Creates the **vertical-slice** directory structure (`model/`, `port/`, `persistence/`, `messaging/`, `exception/`, `config/`, plus a `.gitkeep`'d placeholder feature package).
2. Generates a `build.gradle` applying the `org.springframework.boot` and `io.spring.dependency-management` plugins, plus the minimal dependency set every service needs from minute one: Spring Boot web/actuator/springdoc starters, plus JUnit/ArchUnit/spring-data-commons for the generated test. **Lombok, MapStruct, `spring-boot-starter-validation`, Mockito, and AssertJ are deliberately *not* pre-declared** — add them when the first real feature needs them. (Pre-declaring unused deps makes `./gradlew buildHealth` flag them as dead weight; see [[scaffold-tooling-fixes]] in the wiki for why this changed.)
3. Generates `<Service>Application.java` and a minimal `src/main/resources/application.yml`.
4. Registers the new module in `settings.gradle` and generates `gradle.lockfile`.
5. Creates `ConventionArchTest.java` from the template in `config/archunit/`.

## How to use

If the user provides a service name as an argument (e.g. `/new-service order-service`), use it directly. Otherwise, ask for a name before proceeding.

The name must be **kebab-case** (e.g. `order-service`, `billing`, `user-management`). The script converts it to a Java package segment by stripping hyphens (e.g. `order-service` becomes `ro.vspac.orderservice`).

Run the script from the project root:

```bash
bash scripts/new-service.sh <service-name>
```

Show the script output to the user. If the script exits with an error (name already exists, invalid format, lockfile generation failure), relay the error message and the captured Gradle log if present.

## After running

Remind the user to **commit the generated `gradle.lockfile`** alongside the rest of the scaffold — it is required for the dependency-locking enforcement configured in the root `build.gradle`.

When the first real feature is added, add only the dependencies it actually needs (Lombok, MapStruct, `spring-boot-starter-validation`, Mockito, AssertJ, etc.) via `gradle/libs.versions.toml` — never raw coordinates in `build.gradle`. Don't restore the full pre-declared set "just in case"; that's exactly what made `buildHealth` unhappy before.

