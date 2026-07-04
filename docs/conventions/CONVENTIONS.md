# Conventions

> Single index for every convention, decision record, runbook, and tooling artefact that AI agents and humans need before touching the codebase.
>
> Claude Code loads `.claude/rules/*.md` files automatically by glob match when working with a matching file. All other linked documents below must be in the agent's context or explicitly fetched before acting.

## Top-level guides

| Document | Scope |
|----------|-------|
| [AGENTS.md](../../AGENTS.md) | Architecture, build system, dependency management, common tasks, code quality |
| [.claude/rules/](../../.claude/rules/) | Glob-scoped coding/process rules — Claude Code loads each automatically when it works with a matching file |
| [README.md](../../README.md) | Repo overview and quick start |

## Decision records

ADRs live in [`docs/adr/`](../adr/). Configuration: the path is recorded in [`.adr-dir`](../../.adr-dir) and consumed by `adr-tools` (human developer tooling only — see [shell.nix](../../shell.nix)).

| ADR | Topic |
|-----|-------|
| [0001](../adr/0001-record-architecture-decisions.md) | Record architecture decisions |
| [0002](../adr/0002-pragmatic-vertical-slice-architecture.md) | Pragmatic vertical-slice architecture with a pure domain model |

See [.claude/rules/adr.md](../../.claude/rules/adr.md) for when an ADR is required and how to create one.

## Tooling

| Path | Purpose |
|------|---------|
| [`scripts/lint.sh`](../../scripts/lint.sh) | One `./gradlew lintAll` invocation: Spotless check, Checkstyle, PMD, Forbidden-APIs, Modernizer, SpotBugs, ErrorProne+NullAway, ArchUnit (`archTest`), Build Health — plus version check. Fires on every Stop hook |
| [`scripts/check-gradle-versions.sh`](../../scripts/check-gradle-versions.sh) | Rejects hardcoded versions in `build.gradle` (incl. `toolVersion`); plugin versions in `settings.gradle` `pluginManagement` are the single exemption |
| [`scripts/new-service.sh`](../../scripts/new-service.sh) | Scaffolds a new Spring Boot service module |
| [`config/checkstyle/checkstyle.xml`](../../config/checkstyle/checkstyle.xml) | Bans `System.out`, `@Data`, `@Value`, `@Getter/@Setter`, legacy date types, MapStruct `componentModel = "spring"` |
| [`config/archunit/ConventionArchTest.java.template`](../../config/archunit/ConventionArchTest.java.template) | Per-service architecture rules — copied into every new service's `src/archTest/java` |
| [`.claude/hooks/rules-injector.py`](../../.claude/hooks/rules-injector.py) | PostToolUse hook — injects matching `.claude/rules/*.md` right after `Write`/`Edit`, closing the new-file gap where rules only load on read |
| [`.githooks/commit-msg`](../../.githooks/commit-msg) | Enforces Conventional Commits format |

