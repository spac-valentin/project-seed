---
title: "Build, Lint & Quality Tooling"
type: "feature"
status: "active"
source_paths:
  - "build.gradle"
  - "settings.gradle"
  - "gradle/libs.versions.toml"
  - "scripts/lint.sh"
  - "scripts/check-gradle-versions.sh"
  - "scripts/new-service.sh"
  - "config/checkstyle/checkstyle.xml"
  - "config/archunit/ConventionArchTest.java.template"
  - "shell.nix"
  - ".adr-dir"
updated_at: "2026-06-26"
---

# Build, Lint & Quality Tooling

## Gradle setup

Groovy DSL only (no `.gradle.kts`). Root `build.gradle` applies shared config to every subproject with a Java
plugin: Spotless (`importOrder`, `removeUnusedImports`, `forbidWildcardImports`, `cleanthat`,
`googleJavaFormat`), Checkstyle (`config/checkstyle/checkstyle.xml`, `maxErrors=0`, `maxWarnings=0`), BOM-pinned
SLF4J/Spring Boot/JUnit, and JUnit Platform test execution forced to UTC. `gradle/libs.versions.toml` is the
single version source — see [[coding-conventions]] for the "never hardcode a version" rule it backs.

Root tasks:
- `installGitHooks` — sets `git config core.hooksPath .githooks`.
- `checkGradleVersions` — runs `scripts/check-gradle-versions.sh`.

`settings.gradle` registers the `com.autonomousapps.build-health` plugin repo-wide (`./gradlew buildHealth`
detects unused/misconfigured deps) and `include`s `account-service`, the first registered module.

Root `build.gradle` also configures `dependencyAnalysis { structure { bundle(...) } }` for four groups
(`spring`, `springdoc`, `archunit`, `junit`). Spring Boot "starters" (and similar aggregator POMs like
`archunit-junit5`, `junit-jupiter`) are empty — the classes a service imports live in their transitive deps —
so without bundling, `buildHealth` flags every starter as "unused" and asks for the transitive artifact to be
declared directly instead. Bundling treats each group as one logical dependency, so declaring the starter
satisfies usage of anything transitively in its bundle. See [[scaffold-tooling-fixes]] for how this was
discovered (account-service is the first module `buildHealth` ever ran against).

## Checkstyle bans (config/checkstyle/checkstyle.xml)

Regex-based checks at `error` severity: `System.out`/`System.err`, Lombok `@Data`/`@Value`/`@Getter`/`@Setter`,
and `java.util.Date`/`java.sql.Date`/`java.sql.Timestamp` imports. These back the Lombok and date rules in
[[coding-conventions]]. The legacy-date-imports check (`IllegalImport`) no longer sets a `message` property —
that module doesn't support one, and the unsupported property broke `checkstyleMain` outright for every Java
file in the repo until `account-service` (the first Java module ever checkstyled here) caught it. See
[[scaffold-tooling-fixes]].

## ArchUnit convention template

[config/archunit/ConventionArchTest.java.template](../../config/archunit/ConventionArchTest.java.template) is
stamped into every new service by `scripts/new-service.sh` (placeholders `PACKAGE_PLACEHOLDER`/`SERVICE_NAME`
substituted via `sed`). Enforces: domain model purity (no Spring/JPA/validation deps in `model/`), `port/`
must not depend on `persistence/`/`messaging/`/`config/`, no field injection, no `@Component`/`@Service`
scanning, no `Optional` fields, `port/` classes suffixed `Port`, no `Pageable` in `model/`, no standard-stream
access, no `java.util.logging`.

The four rules that scan a specific package (`model/` x2, `port/` x2) carry `.allowEmptyShould(true)` —
without it, ArchUnit fails the rule outright with "failed to check any classes" when that package has no
classes yet (e.g. a fresh scaffold with no persistence/messaging code), which is the normal state for a
service that hasn't grown into every layer yet. See [[scaffold-tooling-fixes]].

## Container images: Jib

`gradle/libs.versions.toml` has a `jib-gradle-plugin` alias (`com.google.cloud.tools.jib`); services apply it
via `alias(libs.plugins.jib.gradle.plugin)` and configure `from.image`/`to.image`/`container.ports` directly
in their own `build.gradle` (no Dockerfile). The Jib Gradle plugin does not yet support Gradle's configuration
cache (`org.gradle.configuration-cache=true` is set repo-wide in `gradle.properties`) — every `jib*` task must
be marked `notCompatibleWithConfigurationCache(...)` in the service's `build.gradle`, rather than disabling
the cache repo-wide. See [[scaffold-tooling-fixes]].

## scripts/lint.sh

Runs Spotless + Checkstyle + the Gradle version check. Skips the Java/Gradle steps entirely if `git status`
shows no dirty `.java` or `build.gradle` files (so doc-only edits don't trigger a Gradle invocation) unless
`--force` is passed. Wired as a `PostToolUse` hook in [.claude/settings.json](../../.claude/settings.json) — it
runs automatically after every `Write`/`Edit`/`MultiEdit` in a Claude Code session.

## scripts/check-gradle-versions.sh

Greps every `build.gradle` for `group:artifact:version`-shaped literals or `version "..."` blocks, excluding
`libs.*` references and comments. Exits non-zero (and prints the offending file/line) on any hit.

## Nix shell

[shell.nix](../../shell.nix) provides `adr-tools`, `kubernetes-helm`, Node 22, and a Python venv. On shell entry
it creates a local venv for `adr-viewer` (exposes a `view-adrs` shell function serving ADRs on :8000) and installs
the `@fission-ai/openspec` CLI globally into a repo-local npm prefix if missing — required by the
[[openspec-workflow]] skills. ADR directory path is configured in [.adr-dir](../../.adr-dir), consumed by
`adr-tools`' `adr-new`.
