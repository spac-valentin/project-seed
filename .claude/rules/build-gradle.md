---
description: Gradle build file and dependency version catalog rules
globs:
  - "**/build.gradle"
  - "**/libs.versions.toml"
alwaysApply: false
---

Source: [AGENTS.md § Dependency Management](../../AGENTS.md#dependency-management), [docs/conventions/CODING.md § Dependencies](../../docs/conventions/CODING.md#dependencies)

- **Never hardcode a version in `build.gradle`** — no `group:artifact:version` strings, no `version "1.2.3"` blocks. Blocked by `./gradlew checkGradleVersions` (run by `scripts/lint.sh`).
- Add the alias to `gradle/libs.versions.toml` first (`[versions]`, `[libraries]`, `[bundles]`), then reference as `libs.<alias>` or `libs.bundles.<name>`.
- Pin via BOMs where possible — `enforcedPlatform(libs.<bom>)` for Spring Boot, JUnit, SLF4J. Coordinates pulled in by a BOM are declared without a `version.ref`.
- Lock files are mandatory: every subproject has `dependencyLocking { lockAllConfigurations() }`. Commit `gradle.lockfile` alongside any dependency change — regenerate with `./gradlew :<subproject>:dependencies --write-locks`.
- Adding or replacing a framework/library/infra component requires an ADR (see [adr.md rule](adr.md)).
- Root `build.gradle` holds shared config (Java toolchain, common deps, plugin application); each service/shared module has its own `build.gradle`. Groovy DSL only — not `.gradle.kts`.
- Container images are built with the **Jib** plugin — no Dockerfile.
