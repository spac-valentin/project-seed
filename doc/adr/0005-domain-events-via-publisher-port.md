# 5. Domain events raised on aggregates, published through a port (outbox-ready)

Date: 2026-06-29

## Status

Accepted

## Context

Aggregates need to signal things that happened (e.g. a transfer completing) without the domain layer depending on any specific eventing mechanism. We also know that some services will eventually need transactional (outbox) delivery guarantees, but do not need to build that yet.

Full detail and rationale: see `doc/architecture.md`.

## Decision

- Aggregates extend an `AggregateRoot` base that accumulates events internally via `raise(event)` and exposes them via `pullEvents()`. No Spring dependency in this code.
- After a successful operation, the application service pulls events from the aggregate and publishes them through `application.port.out.DomainEventPublisher` — a port, not a direct framework call.
- The first/current implementation, `adapter.out.events.SpringDomainEventPublisherAdapter`, wraps Spring's `ApplicationEventPublisher`.

## Consequences

- Domain model stays free of any eventing framework dependency.
- The publishing *mechanism* can change without touching domain or application code, because it's hidden behind a port.
- **Enabled, not yet built:** when transactional delivery guarantees are needed (the DB write and the event publish must succeed or fail together), the same port can be re-implemented as an outbox-writing adapter — write the event to an `outbox` table in the same transaction as the aggregate save, with a separate poller or CDC process shipping rows to the message broker asynchronously. This swap is contained entirely within `adapter.out.events`.
- **Enabled, not yet built:** idempotency-key handling for inbound POST requests can be added later as a small port (e.g. `IdempotencyStore.tryReserve(key)`) checked at the start of the relevant application service method, without requiring any change to this layering.
- Today's in-process Spring event delivery does not provide the atomicity guarantee an outbox would; this is accepted for now and revisited when a specific service needs it.
