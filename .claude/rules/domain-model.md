---
description: Pure domain model rules for model/ packages
globs:
  - "**/model/**/*.java"
alwaysApply: false
---

Source: [AGENTS.md § Architecture Rules](../../AGENTS.md#architecture-rules-enforced-by-archunit), [ADR-0002](../../docs/adr/0002-pragmatic-vertical-slice-architecture.md), [docs/conventions/CONVENTIONS.md § Architectural rules](../../docs/conventions/CONVENTIONS.md#architectural-rules-at-a-glance)

- `model/` must **not** import Spring, JPA (`jakarta.persistence`), or `jakarta.validation` classes — domain model purity, enforced by ArchUnit.
- No JPA/Spring annotations on domain model classes. JPA entities live in `persistence/` and are mapped to/from the domain model (via MapStruct).
- Domain models are immutable, framework-free plain Java objects.
- Value objects with < 3 fields → `record`; >= 3 fields → `@Builder(toBuilder = true)`. Non-null fields get `@NonNull`.
- No `Optional` as a field (ArchUnit-banned) — return type only.
- No Spring `Pageable` in `model/` (ArchUnit-banned) — convert to a domain-level abstraction at the boundary if pagination is needed.
- Use `Instant` for all timestamps (UTC).
