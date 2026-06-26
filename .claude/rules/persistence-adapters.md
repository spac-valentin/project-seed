---
description: Persistence adapter rules for persistence/ packages (JPA entities, repositories)
paths:
  - "**/persistence/**/*.java"
---

- `persistence/` is the outbound adapter layer: JPA entities, Spring Data repositories, and mappers implementing the `port/` interfaces.
- JPA entities are separate from domain `model/` classes — map between them with **MapStruct**.
- Mapper interfaces for entity-to-domain mapping live in `persistence/` (DTO mappers live in the feature package instead).
- Constructor injection only; wire via `@Configuration` + `@Bean`, not `@Component`/`@Repository` scanning.
