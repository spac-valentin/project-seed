# project-seed

A starter mono-repo for Java 25 + Spring Boot 4.1 microservices following a **pragmatic vertical-slice architecture** with a pure domain model (see [ADR-0002](docs/adr/0002-pragmatic-vertical-slice-architecture.md)).

## Read this first

**[AGENTS.md](AGENTS.md)** is the single source of truth for both human developers and AI coding agents. It covers architecture, build system, dependency management, conventions, and common tasks.

The conventions index lives at **[docs/conventions/CONVENTIONS.md](docs/conventions/CONVENTIONS.md)**.

## Quick start

```bash
./gradlew installGitHooks    # configure git to use .githooks/
./gradlew build              # full build, including ArchUnit checks
./scripts/lint.sh            # Spotless + Checkstyle + version check
```

## Scaffolding a new service

```bash
bash scripts/new-service.sh <service-name>
```

The name must be lowercase kebab-case (e.g. `order-service`). The script creates the vertical-slice package structure, a Spring Boot `build.gradle`, an ArchUnit convention test, and registers the module in `settings.gradle`.

## Documentation

| Path | Purpose |
|------|---------|
| [AGENTS.md](AGENTS.md) | Top-level guide for humans and AI agents |
| [docs/conventions/](docs/conventions/) | Coding conventions, naming, testing, API design |
| [docs/adr/](docs/adr/) | Architecture decision records |
| [docs/runbooks/](docs/runbooks/) | Operational runbooks (template: [TEMPLATE.md](docs/runbooks/TEMPLATE.md)) |
| [.claude/](.claude/) | Claude Code agents and skills |
