---
description: Feature service (business logic) naming and wiring conventions
globs:
  - "**/*Service.java"
alwaysApply: false
---

Source: [AGENTS.md § Architecture](../../AGENTS.md#architecture--vertical-slices-with-pure-domain), [docs/conventions/CODING.md § Naming](../../docs/conventions/CODING.md#naming)

- Name after the use-case, **no `Impl` suffix** (e.g. `CreateOrderService`, not `OrderServiceImpl`).
- Lives in its feature package alongside the controller, DTOs, and mapper for that feature.
- Depends on outbound `port/` interfaces, never directly on `persistence/`/`messaging/` implementations.
- Constructor injection only; **no `@Component`/`@Service` annotation** — wire via `@Configuration` + `@Bean` (ArchUnit-enforced).
- Unit-test by instantiating manually and injecting mocked outbound ports — must not start a Spring context.
