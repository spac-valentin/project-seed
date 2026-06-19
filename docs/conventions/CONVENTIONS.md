# Conventions

> Single index for every convention, decision record, runbook, and tooling artefact that AI agents and humans need before touching the codebase.
>
> Both AI agents and human developers **must** read the linked documents before writing or reviewing code.

## Top-level guides

| Document | Scope |
|----------|-------|
| [AGENTS.md](../../AGENTS.md) | Architecture, build system, dependency management, common tasks, code quality |
| [CODING.md](CODING.md) | Naming, types, error handling, DI, API design, logging, testing, dependencies |
| [README.md](../../README.md) | Repo overview and quick start |
| [DESIGN.md](../DESIGN.md) | UI design tokens (placeholder until a UI module is added) |
| [AGENT-PROTOCOL.md](../AGENT-PROTOCOL.md) | Data shapes consumed by the `gem-*` subagents |

## Decision records

ADRs live in [`docs/adr/`](../adr/). Configuration: the path is recorded in [`.adr-dir`](../../.adr-dir) and consumed by `adr-tools` (see [shell.nix](../../shell.nix)).

| ADR | Topic |
|-----|-------|
| [0001](../adr/0001-record-architecture-decisions.md) | Record architecture decisions |
| [0002](../adr/0002-pragmatic-vertical-slice-architecture.md) | Pragmatic vertical-slice architecture with a pure domain model |

### What requires an ADR

- Adding or replacing a framework, library, or infrastructure component.
- Changing the architecture of a service or the overall system.
- Introducing a new communication pattern or protocol.
- Changing the testing strategy or build pipeline in a significant way.

Use `adr-new "<title>"` from inside the Nix shell (`nix-shell`) — it creates a numbered ADR in `docs/adr/`.

## Runbooks

Operational runbooks live in [`docs/runbooks/`](../runbooks/). New runbooks should start from [TEMPLATE.md](../runbooks/TEMPLATE.md).

## Tooling

| Path | Purpose |
|------|---------|
| [`scripts/lint.sh`](../../scripts/lint.sh) | Spotless + Checkstyle + version check (skips Java steps when no Java files changed) |
| [`scripts/check-gradle-versions.sh`](../../scripts/check-gradle-versions.sh) | Rejects hardcoded versions in `build.gradle` |
| [`scripts/new-service.sh`](../../scripts/new-service.sh) | Scaffolds a new Spring Boot service module |
| [`config/checkstyle/checkstyle.xml`](../../config/checkstyle/checkstyle.xml) | Bans `System.out`, `@Data`, `@Value`, `@Getter/@Setter`, legacy date types |
| [`config/archunit/ConventionArchTest.java.template`](../../config/archunit/ConventionArchTest.java.template) | Per-service architecture rules — copied into every new service |
| [`.githooks/commit-msg`](../../.githooks/commit-msg) | Enforces Conventional Commits format |

## Skills (Claude Code)

| Skill | When to use |
|-------|-------------|
| [`new-service`](../../.claude/skills/new-service/SKILL.md) | Scaffold a new Spring Boot microservice |
| [`update-deps`](../../.claude/skills/update-deps/SKILL.md) | Refresh `libs.versions.toml` and regenerate lock files |

## Git workflow

### Branching

- Branch naming: `<username>/<task-id>` (e.g., `vspac/SEED-42`).
- Small, focused PRs — one concern per PR.
- Squash, or rebase + merge.

### Commit messages

Enforced by the `commit-msg` git hook — install with `./gradlew installGitHooks`.

Follow [Conventional Commits](https://www.conventionalcommits.org/):

```
<type>(<optional scope>): <description>

[optional body]

[optional footer(s)]
```

Allowed types: `feat`, `fix`, `docs`, `style`, `refactor`, `test`, `chore`, `ci`, `perf`, `build`.

## Architectural rules at a glance

Reinforced by [`config/archunit/ConventionArchTest.java.template`](../../config/archunit/ConventionArchTest.java.template):

- Domain `model/` must not depend on Spring, JPA, or `jakarta.validation`.
- `port/` interfaces must not depend on `persistence/`, `messaging/`, or `config/`.
- No `@Autowired` on fields — constructor injection only.
- No `@Component` / `@Service` — wire via `@Configuration` + `@Bean`.
- `Optional` is a return type only — never a field, parameter, or collection element.
- All classes in `port/` end with `Port`.
- No Spring `Pageable` in `model/`.
- No `System.out`/`System.err` — use SLF4J.
- No `java.util.logging` — use SLF4J.
