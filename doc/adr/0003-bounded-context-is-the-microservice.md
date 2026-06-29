# 3. Bounded context boundary is the microservice; no shared business-logic library across services

Date: 2026-06-29

## Status

Accepted

## Context

This mono-repo hosts 3-4 independently deployable microservices (e.g. `account-service`, `transfer-service`, `notification-service`, `payment-gateway-service`). We need a clear, low-cost rule for where DDD bounded context boundaries sit, and what is/isn't allowed to be shared between services living in the same repo.

Full detail and rationale: see `doc/architecture.md`.

## Decision

- Each microservice is its own bounded context. The service boundary **is** the context boundary — there is no DDD context-mapping concern between layers *within* one service, only between services.
- Each service gets its own root package (e.g. `com.hexabank.transfer`, `com.hexabank.account`) containing its own `domain`/`application`/`adapter`/`infrastructure` packages, per ADR 0002.
- Whether each service is its own Gradle module or several services share a build module is a build-tooling decision, independent of this ADR.
- A `shared`/common package, if one exists in the repo, is **build-time only** (shared Gradle conventions, a shared ArchUnit test base, shared lint config). It must **not** become a shared business-logic dependency — no shared domain value objects, entities, or aggregates consumed by more than one service's domain layer.
- If duplication of small types (e.g. a `Money` value object) across services becomes painful, the answer is generated DTOs from a shared API contract (OpenAPI/proto), not a shared domain JAR.

**Explicitly out of scope for this ADR** (covered elsewhere, not by this document): resilience patterns for cross-service calls (timeouts, circuit breakers), consumer-driven contract testing, and event schema versioning across service boundaries.

## Consequences

- Services can evolve their internal domain model independently without coordinating a shared library release.
- Some duplication of small types across services is expected and accepted as the cost of independence.
- A reviewer/architect can reject a PR that introduces a shared domain dependency between services on this rule alone, without re-litigating the tradeoff each time.
- This ADR does not, by itself, give us resilience or contract-safety between services — those must be addressed by separate documentation/ADRs before relying on synchronous cross-service calls in production.
