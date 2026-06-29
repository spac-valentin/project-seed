# 6. Cross-service reads composed via ports/APIs, not cross-schema joins; materialized view as a later evolution

Date: 2026-06-29

## Status

Accepted

## Context

Some read use cases need data that spans multiple tables. Sometimes those tables belong to the same service (same database); sometimes the data is owned by a different microservice (a different database entirely, since each service owns its own schema).

Full detail and rationale: see `doc/architecture.md`.

## Decision

- A query joining tables within the *same* bounded context (same service, same database) is implemented as a single SQL/JPQL join inside the relevant query adapter.
- A query needing data owned by a *different* bounded context is implemented by calling that other service's own query port/API and composing the results in the calling service's adapter. Cross-schema joins are never attempted (and are not physically possible, since each service has its own database).

**Explicitly out of scope for this ADR:** resilience handling (timeouts, circuit breakers, fallback behavior) for the live cross-service call itself — see ADR 0003 and separate resilience documentation.

## Consequences

- Same-context joins carry no architectural risk; they're a private implementation detail of one service's own tables.
- Cross-service composition keeps each service's schema private, at the cost of a live network call per composed read and exposure to the other service's availability/latency.
- **Enabled, not yet built:** if a cross-service composed read becomes a hot path and the live fan-out becomes a performance or coupling problem, the next step is a materialized read model — a dedicated denormalized view table kept in sync via the domain-event infrastructure from ADR 0005 (a projector subscribes to the relevant events from other services and updates the view table). The query adapter then becomes a single flat `SELECT` against that view instead of a live composition.
- This evolution should be triggered by measured fan-out cost, not built speculatively ahead of need.
