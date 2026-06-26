---
title: "Vertical-Slice Architecture with Pure Domain"
type: "concept"
status: "active"
source_paths:
  - "docs/adr/0002-pragmatic-vertical-slice-architecture.md"
  - "AGENTS.md"
  - ".claude/rules/domain-model.md"
  - ".claude/rules/outbound-ports.md"
  - ".claude/rules/persistence-adapters.md"
  - ".claude/rules/messaging-adapters.md"
  - ".claude/rules/controllers.md"
  - ".claude/rules/services.md"
  - ".claude/rules/mappers-dtos.md"
updated_at: "2026-06-26"
---

# Vertical-Slice Architecture with Pure Domain

[ADR-0002](../../docs/adr/0002-pragmatic-vertical-slice-architecture.md) supersedes an earlier full hexagonal
(ports & adapters) structure. Full hexagonal needed 7+ files per feature (inbound port, domain service, outbound
port, controller, DTO, mapper, config) — too much ceremony for small PRs and for AI agents that need predictable,
few-hop file locations.

## Decision

Organize every micro-service by **feature**, not by layer, while keeping two ideas from hexagonal:

- **Pure domain model** — `model/` has zero Spring/JPA annotations (ArchUnit-enforced).
- **Outbound ports** — external dependencies (DB, Pub/Sub, external APIs) are accessed through `port/` interfaces.

Dropped: inbound port interfaces (controllers call services directly — only add one when two inbound adapters,
e.g. REST + Pub/Sub, share a use-case) and the adapter-isolation rule (controller and repository impl for a
feature can live side by side).

## Package layout

```
ro.vspac.<service>/
├── <Service>Application.java
├── model/        # framework-free domain entities, VOs, enums
├── <feature>/    # Controller + Service + Request + Response + Mapper, together
├── port/         # outbound interfaces, suffixed `Port`
├── persistence/  # JPA entities, Spring Data repos, port impls, MapStruct entity<->domain mappers
├── messaging/     # Pub/Sub publishers/subscribers implementing port/ interfaces
├── exception/    # domain exceptions
└── config/       # @Configuration + @Bean wiring (no @Component/@Service scanning)
```

This is generated automatically by the [new-service scaffolding](../features/repo-scaffolding.md) skill/script.

## Per-package rules

- `model/` — no Spring, no `jakarta.persistence`, no `jakarta.validation` imports; immutable; `record` for <3
  fields, `@Builder(toBuilder=true)` for ≥3; no `Optional` fields; no Spring `Pageable`. See
  [[coding-conventions]].
- `port/` — interfaces only, must end in `Port`; must not depend on `persistence/`, `messaging/`, or `config/`.
- `persistence/` — JPA entities separate from `model/`, mapped via MapStruct; constructor injection, `@Bean`
  wiring only.
- `messaging/` — Pub/Sub publishers/subscribers implementing `port/` contracts; services never know about
  Pub/Sub directly.
- `*Controller.java` — calls services directly; RESTful, versioned under `/api/v1/...`; failures **must** return
  RFC 9457 Problem Details via `ProblemDetail`/`@ControllerAdvice`, never a custom error envelope; OpenAPI via
  springdoc.
- `*Service.java` — named after the use-case (no `Impl` suffix); depends on `port/` interfaces only; no
  `@Component`/`@Service` annotation; unit-tested by manual instantiation with mocked ports, no Spring context.
- `*Mapper.java`, `*Request.java`, `*Response.java` — MapStruct mappers; DTOs are records that never leak into
  `model/`.

## Consequences

A feature PR typically touches 2–4 files in one package. AI agents find all related code for a flow in one
place. Less structural enforcement means feature-boundary judgment relies on code review rather than the package
layout itself.

See [[account-service-plan]] for the first real application of this architecture — `account-service`'s
`hello/` feature package (`HelloController` + `HelloResponse`) is implemented, see
[[account-service-hello-endpoint]] — and [[repo-scaffolding]] for how a new service is generated.

Note: controllers carry `@RestController` and are picked up by Spring Boot's default component scan, like any
standard Spring Boot app — this differs from services/business logic (and from `config/`'s wiring), which are
always wired explicitly via `@Configuration` + `@Bean` and never carry `@Component`/`@Service`. An earlier
draft of `.claude/rules/controllers.md` stated controllers were *also* scan-excluded, which isn't literally
possible (Spring MVC's handler-mapping needs the annotation) and wasn't what ArchUnit actually enforces; this
was corrected once the first controller in the repo was written. See [[scaffold-tooling-fixes]].
