---
description: Pub/Sub messaging adapter rules for messaging/ packages
globs:
  - "**/messaging/**/*.java"
alwaysApply: false
---

Source: [AGENTS.md § Common Tasks](../../AGENTS.md#common-tasks)

- `messaging/` holds Pub/Sub publishers and subscribers implementing the `port/` outbound interfaces (e.g. `OrderEventPublisher`).
- Publishers: define the outbound port in `port/` first, then implement the adapter here using Spring Cloud GCP Pub/Sub. Services call the port — they must not know about Pub/Sub directly.
- Subscribers: map the inbound message to a domain command and call the relevant feature service. Place the subscriber in its feature package, or here if it doesn't belong to one feature.
- Constructor injection only; wire via `@Configuration` + `@Bean`.
