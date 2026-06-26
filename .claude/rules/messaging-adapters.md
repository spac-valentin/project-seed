---
description: Pub/Sub messaging adapter rules for messaging/ packages
paths:
  - "**/messaging/**/*.java"
---

- `messaging/` holds Pub/Sub publishers and subscribers implementing the `port/` outbound interfaces.
- Publishers: define the outbound port in `port/` first (e.g. `OrderEventPublisherPort`), then implement the adapter here (e.g. `GcpOrderEventPublisher implements OrderEventPublisherPort`) using Spring Cloud GCP Pub/Sub. Services call the port — they must not know about Pub/Sub directly.
- Subscribers: map the inbound message to a domain command and call the relevant feature service. Place the subscriber in its feature package, or in `messaging/` if it does not belong to a single feature.
- Subscribers must be idempotent — Pub/Sub delivers at-least-once. Use a deduplication key (e.g., message ID or a business identifier) to detect and discard duplicate deliveries.
- Constructor injection only; wire via `@Configuration` + `@Bean`.
