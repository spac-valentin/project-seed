---
description: Persistence adapter rules for persistence/ packages (JPA entities, repositories)
globs:
  - "**/persistence/**/*.java"
alwaysApply: false
---

Source: [AGENTS.md § Architecture](../../AGENTS.md#architecture--vertical-slices-with-pure-domain), [docs/conventions/CODING.md § Mapping](../../docs/conventions/CODING.md#mapping)

- `persistence/` is the outbound adapter layer: JPA entities, Spring Data repositories, and mappers implementing the `port/` interfaces.
- JPA entities are separate from domain `model/` classes — map between them with **MapStruct**.
- Mapper interfaces for entity-to-domain mapping live in `persistence/` (DTO mappers live in the feature package instead).
- Constructor injection only; wire via `@Configuration` + `@Bean`, not `@Component`/`@Repository` scanning.
