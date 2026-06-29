# Domain Events

Full rationale: `doc/architecture.md`, ADR `doc/adr/0005-domain-events-via-publisher-port.md`.

## Rules

- Aggregates raise events via `AggregateRoot.raise(event)` and the application service collects them via `pullEvents()` after a successful operation — do not call `ApplicationEventPublisher` or any Spring eventing API directly from `domain`.
- The application service publishes pulled events through `application.port.out.DomainEventPublisher` — never inject `ApplicationEventPublisher` directly into an application service; go through the port.
- The current implementation of `DomainEventPublisher` (`adapter.out.events.SpringDomainEventPublisherAdapter`) wraps Spring's in-process `ApplicationEventPublisher`. This is intentionally swappable.
- Do **not** preemptively build an outbox table/poller unless explicitly asked to. The port exists specifically so that swap can happen later inside `adapter.out.events` alone, without touching `domain` or `application`. If a task asks for "reliable"/"transactional" event delivery, that's the signal the outbox swap is actually needed — flag it rather than silently building it as a side effect of an unrelated change.
- Idempotency-key handling for inbound POST requests, if needed, should be added as a small port (e.g. `IdempotencyStore.tryReserve(key)`) checked at the start of the application service method — don't bypass the port pattern and check ad hoc inside a controller.
