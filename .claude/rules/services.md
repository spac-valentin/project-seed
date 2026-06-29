---
description: Feature service (business logic) naming and wiring conventions
paths:
  - "**/*Service.java"
---

- Lives in its feature package alongside the controller, DTOs, and mapper for that feature.
- Depends on outbound `port/` interfaces, never directly on `persistence/`/`messaging/` implementations.
- Unit-test by instantiating manually and injecting mocked outbound ports — must not start a Spring context.
- Do not annotate services with `@Transactional` — transaction boundaries are managed by persistence adapter implementations (ArchUnit-enforced: `feature_services_must_not_be_transactional`).
- Throw domain exceptions (e.g. `OrderNotFoundException`) defined in `exception/`. Do not define exceptions inside feature packages.
