---
description: Feature service (business logic) naming and wiring conventions
paths:
  - "**/*Service.java"
---

- Name after the use-case, **no `Impl` suffix** (e.g. `CreateOrderService`, not `OrderServiceImpl`).
- Lives in its feature package alongside the controller, DTOs, and mapper for that feature.
- Depends on outbound `port/` interfaces, never directly on `persistence/`/`messaging/` implementations.
- Constructor injection only; **no `@Component`/`@Service` annotation** — wire via `@Configuration` + `@Bean` (ArchUnit-enforced).
- Unit-test by instantiating manually and injecting mocked outbound ports — must not start a Spring context.
- Do not annotate services with `@Transactional` — transaction boundaries are managed by persistence adapter implementations.
- Throw domain exceptions (e.g. `OrderNotFoundException`) defined in `exception/`. Do not define exceptions inside feature packages.
