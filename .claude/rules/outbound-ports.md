---
description: Outbound port interface rules for port/ packages
paths:
  - "**/port/**/*.java"
---

- `port/` holds outbound interfaces only (repository, gateway, publisher contracts) — external dependencies the domain/services need.
- All classes in `port/` **must** end with the suffix `Port` (ArchUnit-enforced), e.g. `OrderPersistencePort`, `OrderEventPublisherPort`. Names like `OrderEventPublisher` or `OrderRepository` (missing the suffix) must be renamed.
- `port/` interfaces must **not** depend on `persistence/`, `messaging/`, or `config/` (ArchUnit-enforced) — ports are the abstraction; adapters implement them, never the reverse.
- Implementations live in `persistence/` (repository ports), `messaging/` (publisher/subscriber ports), or `gateway/` (external HTTP/gRPC client adapters). Create `gateway/` when an external HTTP/gRPC client is needed — no designated package exists yet; raise an ADR.
- Feature services depend on these interfaces, never directly on adapter implementations.
- No inbound port interfaces by default — only introduce one when multiple inbound adapters (e.g. REST + Pub/Sub) invoke the same use-case.
