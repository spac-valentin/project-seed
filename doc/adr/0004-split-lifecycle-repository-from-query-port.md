# 4. Split lifecycle repository port from query port; separate domain model from persistence model where it earns its cost

Date: 2026-06-29

## Status

Accepted

## Context

A naive hexagonal implementation puts every persistence access method — lifecycle operations (`save`, `findById`) and arbitrary read/report queries (filtering, pagination, sorting, joins) — on the same domain repository port. This leaks query-shape decisions, which are driven by UI/reporting needs, into the domain interface, and forces every aggregate to be hydrated even for flat read-only views.

Full detail and rationale: see `doc/architecture.md`.

## Decision

- `domain.<Aggregate>Repository` exposes only aggregate lifecycle operations: `save`, `findById`/`load`, `nextIdentity`. Nothing else.
- Any query shaped by filtering, pagination, sorting, or reporting needs lives in `application.port.out.<Aggregate>QueryPort`, implemented in `adapter.out.persistence.query`, and returns DTOs/projections — never the domain aggregate type.
- Aggregates with real invariants get a dedicated domain model (plain POJO, framework-free) separate from the JPA entity, connected via a mapper. Contexts/aggregates without meaningful invariants (e.g. static reference data) may skip the domain model and adapter split entirely: controller → service → Spring Data repo → JPA entity directly.
- Mapping between domain model, JPA entity, and web DTOs is done with MapStruct, not hand-written mapper code, to get compile-time-checked field mapping instead of silent drops on schema change.

## Consequences

- Read paths do not pay the cost of hydrating a full aggregate when a flat projection is sufficient.
- The domain repository port stays small and stable; new report/filter requirements never require a domain-layer change.
- We maintain up to three object representations for non-trivial aggregates (domain, JPA, web DTO) and the mappers between them — accepted as a real, ongoing maintenance cost, mitigated by MapStruct rather than hand-written mappers.
- This split is applied selectively: trivial CRUD contexts are explicitly permitted to skip it rather than copying the full structure unconditionally.
