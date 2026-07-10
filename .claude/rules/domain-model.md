---
description: Pure domain model rules for model/ packages
paths:
  - "**/model/**/*.java"
---
Source: [ADR-0002](../../docs/adr/0002-pragmatic-vertical-slice-architecture.md)

- `model/` must **not** import Spring, JPA (`jakarta.persistence`), or bean-validation (`jakarta.validation`) classes — domain model purity, enforced by ArchUnit. Use Lombok's `@NonNull` (compile-time, not a `jakarta.validation` runtime constraint) for non-null fields.
- No Spring, JPA, or bean-validation annotations on domain model classes. JPA entities live in `persistence/` and are mapped to/from the domain model (via MapStruct).
- Domain models are immutable, framework-free plain Java objects. General record/`@Builder`/`@NonNull` conventions: see [java-general.md](java-general.md).
- Aggregate roots (entities that own invariants and are the unit of persistence, e.g. `Order`, `Transfer`) extend the shared `AggregateRoot` base class, also placed in `model/`. They are **plain immutable classes, not records** — records cannot extend a base class, so this is the one deliberate exception to the record-by-default rule in `java-general.md`. Final fields, no setters; methods that change state return a new instance. ArchUnit-enforced (`aggregate_roots_must_not_be_records`): any class extending `AggregateRoot` must not be a Java `record`.
- `AggregateRoot` accumulates domain events raised during a method call via `raise(event)` and exposes them via `pullEvents()`. Do not call any Spring or messaging API from `model/` — the feature service pulls events after a successful persistence operation and publishes them through the feature's outbound publisher port (`port/`).
- No Spring `Pageable` in `model/` (ArchUnit-banned) — convert to a domain-level abstraction at the boundary if pagination is needed.
- **Parse, don't validate — use precise types from day one.** When a field has a JDK type that already models its constraint (`java.util.Currency` for ISO-4217 codes, `java.net.URI` for URIs, `java.time.Instant` for timestamps, etc.), use that type — never `String`. Entity identifiers must use typed wrappers (e.g., `AccountId(UUID value)`) from the moment the field is introduced, not deferred to a later layer. If a task list places the typed wrapper in a later layer but the raw field already exists, pull the wrapper forward.
