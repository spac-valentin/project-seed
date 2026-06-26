---
description: Outbound port interface rules for port/ packages
globs:
  - "**/port/**/*.java"
alwaysApply: false
---

Source: [AGENTS.md § Architecture](../../AGENTS.md#architecture--vertical-slices-with-pure-domain), [docs/conventions/CONVENTIONS.md § Architectural rules](../../docs/conventions/CONVENTIONS.md#architectural-rules-at-a-glance)

- `port/` holds outbound interfaces only (repository, gateway, publisher contracts) — external dependencies the domain/services need.
- All classes in `port/` **must** end with the suffix `Port` (ArchUnit-enforced), e.g. `OrderPersistencePort`, `OrderEventPublisher` → rename to end in `Port`.
- `port/` interfaces must **not** depend on `persistence/`, `messaging/`, or `config/` (ArchUnit-enforced) — ports are the abstraction; adapters implement them, never the reverse.
- Implementations live in `persistence/` (repository ports) or `messaging/` (publisher/subscriber ports).
- Feature services depend on these interfaces, never directly on adapter implementations.
- No inbound port interfaces by default — only introduce one when multiple inbound adapters (e.g. REST + Pub/Sub) invoke the same use-case.
