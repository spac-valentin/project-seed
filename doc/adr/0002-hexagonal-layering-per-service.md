# 2. Pragmatic hexagonal layering within each microservice

Date: 2026-06-29

## Status

Accepted

## Context

We are building a mono-repo of 3-4 Spring Boot microservices. We want the benefits of hexagonal architecture (ports & adapters) — testable, framework-independent business logic, clear dependency direction — without paying the full cost of a purist implementation, which tends to produce excessive ceremony (interfaces with one implementation, hand-rolled DI to avoid framework annotations, etc.) for limited benefit in a Spring Boot codebase.

Full detail and rationale: see `doc/architecture.md`.

## Decision

Within each microservice, code is organized into three layers as packages (not Gradle modules):

- `domain` — aggregates, value objects, domain events, repository port interfaces. Zero dependency on Spring or `jakarta.persistence`/`javax.persistence`.
- `application` — use case services (`@Service`, `@Transactional`), outbound port interfaces (`port.out`). Spring annotations are allowed here; this layer is not held to the same framework-independence standard as `domain`.
- `adapter` — `adapter.in` (e.g. REST controllers) and `adapter.out` (persistence, messaging, external service clients) implementing the outbound ports.

Specific conventions:
- `port.in` (use-case interfaces) are **not** created by default. Controllers call application service classes directly. An interface is introduced only when a use case needs multiple implementations or strict interface-based mocking.
- Component scanning (`@Service`, `@Component`, `@Repository`) is the default wiring mechanism for code we own. Explicit `@Configuration`/`@Bean` classes are reserved for third-party clients, conditional/profile-based wiring, multiple beans of the same interface, or non-trivial construction logic — and live in a single `infrastructure/config` package per service, not scattered per layer.

These boundaries are enforced by an ArchUnit test suite (see `doc/architecture.md`, "ArchUnit enforcement").

## Consequences

- Domain logic is unit-testable without a Spring context.
- Application layer keeps normal Spring ergonomics (`@Transactional`, constructor injection via component scanning) — we are not fighting the framework.
- Fewer interfaces overall than a purist hexagonal implementation; tradeoff is that introducing a `port.in` interface later is a deliberate, visible change rather than a pre-existing pattern everyone follows by default.
- Architectural drift (e.g. a domain class importing `jakarta.persistence`, or `application` reaching into `adapter`) is caught automatically by ArchUnit in CI, not by code review alone.
