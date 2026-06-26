---
title: "Repo Scaffolding & new-service Skill"
type: "feature"
status: "active"
source_paths:
  - "README.md"
  - "AGENTS.md"
  - "scripts/new-service.sh"
  - ".claude/skills/new-service/SKILL.md"
  - ".claude/skills/deploy-local/skill.md"
  - "shared/README.md"
  - "helm/README.md"
  - ".github/workflows/README.md"
updated_at: "2026-06-26"
---

# Repo Scaffolding

`project-seed` is a starter mono-repo for Java 25 / Spring Boot 4.1 microservices — currently **no service code is
committed**; everything is template/tooling plus the [[account-service-plan|planned account-service]].
[AGENTS.md](../../AGENTS.md) is the canonical guide for both humans and AI agents (read before changing anything).

## Scaffolding a new service

```bash
bash scripts/new-service.sh <service-name>   # or invoke the `new-service` skill
```

`scripts/new-service.sh` (kebab-case name required, e.g. `order-service`):

1. Creates the vertical-slice directories (`model`, `port`, `persistence`, `messaging`, `exception`, `config`,
   plus a `_feature_placeholder` to be renamed) — see [[vertical-slice-architecture]].
2. Generates `build.gradle` (Spring Boot starters, Lombok, MapStruct, JUnit/Mockito/AssertJ/ArchUnit) — version
   refs only, never hardcoded coordinates (see [[coding-conventions]]).
3. Generates `<Service>Application.java` and `application.yml` (profiles `local`/`test`/`prod`).
4. Registers the module in `settings.gradle` and runs `./gradlew :<service>:dependencies --write-locks`.
5. Stamps `config/archunit/ConventionArchTest.java.template` into the new module's
   `src/test/.../architecture/ConventionArchTest.java`.

The `new-service` skill wraps the same script and additionally tells the agent to rename
`_feature_placeholder/` and follow up with the next steps printed by the script.

## Local deployment

The `deploy-local` skill drives a service onto a local OrbStack Kubernetes cluster: `kubectl config use-context
orbstack` → `./gradlew :services:<service>:jibDockerBuild` (no Dockerfile — Jib) → `helm install`/`upgrade` against
`services/<service>/deploy/helm/<service>/`. Helm charts are one-per-service
([helm/README.md](../../helm/README.md) — none exist yet, the convention is documented ahead of the first
chart, which will land with `add-account-scaffold`, see [[account-service-plan]]).

## CI

[.github/workflows/](../../.github/workflows/) is intentionally empty in the seed.
[.github/workflows/README.md](../../.github/workflows/README.md) documents the minimum to add once a service
exists: a `ci.yml` running `./gradlew check buildHealth` + `scripts/lint.sh`, and a `release.yml` running
`./gradlew :<service>:jib` per tag.

## Shared modules

`shared/common/` (business-agnostic utilities) and `shared/test-fixtures/` (test builders/fakes/Testcontainers
helpers) exist as empty directories (`.gitkeep` only) — invisible to Gradle until a `build.gradle` is added and
the module is registered in `settings.gradle`. See [[coding-conventions]] for the "no domain logic in shared"
rule.

See [[build-quality-tooling]] for the lint/format/test pipeline every scaffolded module inherits, and
[[gem-agent-system]] for the AI-agent orchestration layer that sits on top of all of this.
