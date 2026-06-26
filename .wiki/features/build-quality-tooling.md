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
detects unused/misconfigured deps) and currently has no `include`d service modules.

## Checkstyle bans (config/checkstyle/checkstyle.xml)

Regex-based checks at `error` severity: `System.out`/`System.err`, Lombok `@Data`/`@Value`/`@Getter`/`@Setter`,
and `java.util.Date`/`java.sql.Date`/`java.sql.Timestamp` imports. These back the Lombok and date rules in
[[coding-conventions]].

## ArchUnit convention template

[config/archunit/ConventionArchTest.java.template](../../config/archunit/ConventionArchTest.java.template) is
stamped into every new service by `scripts/new-service.sh` (placeholders `PACKAGE_PLACEHOLDER`/`SERVICE_NAME`
substituted via `sed`). Enforces: domain model purity (no Spring/JPA/validation deps in `model/`), `port/`
must not depend on `persistence/`/`messaging/`/`config/`, no field injection, no `@Component`/`@Service`
scanning, no `Optional` fields, `port/` classes suffixed `Port`, no `Pageable` in `model/`, no standard-stream
access, no `java.util.logging`.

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
