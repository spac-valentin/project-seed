---
description: Pure domain model rules for model/ packages
paths:
  - "**/model/**/*.java"
---
Source: [ADR-0002](../../docs/adr/0002-pragmatic-vertical-slice-architecture.md)

- `model/` must **not** import Spring, JPA (`jakarta.persistence`), or bean-validation (`jakarta.validation`) classes — domain model purity, enforced by ArchUnit. Use Lombok's `@NonNull` (compile-time, not a `jakarta.validation` runtime constraint) for non-null fields.
- No Spring, JPA, or bean-validation annotations on domain model classes. JPA entities live in `persistence/` and are mapped to/from the domain model (via MapStruct).
- Domain models are immutable, framework-free plain Java objects.
- Value objects with < 3 fields → Java `record`; >= 3 fields → Java `record` with `@Builder(toBuilder = true)`. Place `@NonNull` on the field declaration, not on a constructor parameter.
- No `Optional` as a field (ArchUnit-banned) — return type only.
- No Spring `Pageable` in `model/` (ArchUnit-banned) — convert to a domain-level abstraction at the boundary if pagination is needed.
- Use `Instant` for all timestamps (UTC).
