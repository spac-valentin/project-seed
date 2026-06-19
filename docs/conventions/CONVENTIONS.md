# Conventions

> This document is the top-level index for all project conventions.
> Both human developers and AI agents **must** follow these conventions.

## Documents

| Document | Scope |
|----------|-------|
| [CODING.md](CODING.md) | Naming, style, types, error handling, DI, API design, logging, testing |
| [AGENTS.md](../../AGENTS.md) | Architecture, build system, dependency management, common tasks |

## Decision Records

Architecture changes and new dependency introductions **require** an ADR in `docs/adr/`.
Follow the format established in [ADR-0001](../adr/0001-record-architecture-decisions.md).

### What requires an ADR

- Adding or replacing a framework, library, or infrastructure component
- Changing the architecture of a service or the overall system
- Introducing a new communication pattern or protocol
- Changing the testing strategy or build pipeline in a significant way

## Git Workflow

### Branching

- Branch naming: `<username>/<task-id>` (e.g., `vspac/SEED-42`)
- Small, focused PRs — one concern per PR
- Squash and rebase+merge

### Commit Messages

Follow [Conventional Commits](https://www.conventionalcommits.org/):

```
<type>(<optional scope>): <description>

[optional body]

[optional footer(s)]
```

Types: `feat`, `fix`, `docs`, `style`, `refactor`, `test`, `chore`, `ci`, `perf`, `build`.
