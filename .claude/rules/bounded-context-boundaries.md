# Bounded Context = Microservice

Full rationale: `doc/architecture.md`, ADR `doc/adr/0003-bounded-context-is-the-microservice.md`.

This repo is a mono-repo of independently deployable microservices. Each microservice is its own bounded context.

## Rules

- Each service has its own root package and owns its own `domain`/`application`/`adapter`/`infrastructure` layers (see `hexagonal-layering.md`). Do not introduce a DDD "shared kernel" of domain types reused across more than one service's `domain` layer.
- **Never** add a dependency from one service's `domain` or `application` package onto another service's `domain` or `application` package, even within the same mono-repo. If two services need to share data, that goes through one service's `application.port.out` calling another service's public API/port — not through a shared Java type.
- A `shared`/common package, if present, is **build-time only**: shared Gradle conventions, a shared ArchUnit test base, shared lint config. It must never contain shared domain value objects, entities, or business logic consumed by multiple services' domain layers.
- If you notice the same small type (e.g. a `Money`-like value object) duplicated across services, that is **expected and accepted** — do not "fix" it by extracting a shared domain library. If duplication becomes a real problem, the answer is generating DTOs from a shared API contract (OpenAPI/proto), not a shared JAR — and that's a decision to raise with the user, not to make unilaterally.
- Resilience patterns for cross-service calls (timeouts, circuit breakers), consumer-driven contract testing, and event schema versioning are explicitly **out of scope** for this rule set — don't assume they're covered just because this file exists; check separate documentation/ADRs before relying on cross-service calls being safe in production.
