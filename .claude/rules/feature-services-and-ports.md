---
description: Feature service conventions and outbound port interface rules
paths:
  - "**/*Service.java"
  - "**/port/**/*.java"
---

## Feature Services

- Lives in its feature package alongside the controller, DTOs, and mapper for that feature.
- Depends on outbound `port/` interfaces, never directly on `persistence/`/`messaging/` implementations.
- Unit-test by instantiating manually and injecting mocked outbound ports — must not start a Spring context.
- Do not annotate services with `@Transactional` — transaction boundaries are managed by persistence adapter implementations (ArchUnit-enforced: `feature_services_must_not_be_transactional`).
- Throw domain exceptions (e.g. `OrderNotFoundException`) defined in `exception/`. Do not define exceptions inside feature packages.

## Outbound Ports (`port/`)

- `port/` holds outbound interfaces only (repository, gateway, publisher contracts) — external dependencies the domain/services need.
- All classes in `port/` **must** end with the suffix `Port` (ArchUnit-enforced), e.g. `OrderPersistencePort`, `OrderEventPublisherPort`. Names like `OrderEventPublisher` or `OrderRepository` (missing the suffix) must be renamed.
- `port/` interfaces must **not** depend on `persistence/`, `messaging/`, or `config/` (ArchUnit-enforced) — ports are the abstraction; adapters implement them, never the reverse.
- Implementations live in `persistence/` (repository ports), `messaging/` (publisher/subscriber ports), or `gateway/` (external HTTP/gRPC client adapters). Create `gateway/` when an external HTTP/gRPC client is needed — no designated package exists yet; raise an ADR.
- No inbound port interfaces by default — only introduce one when multiple inbound adapters (e.g. REST + Pub/Sub) invoke the same use-case.
