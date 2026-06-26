---
description: Persistence adapter rules for persistence/ packages (JPA entities, repositories)
paths:
  - "**/persistence/**/*.java"
---

- `persistence/` is the outbound adapter layer: JPA entities, Spring Data repositories, and mappers implementing the `port/` interfaces.
- JPA entities are separate from domain `model/` classes — map between them with **MapStruct**.
- Mapper interfaces for entity-to-domain mapping live in `persistence/` (DTO mappers live in the feature package instead).
- Constructor injection only.
- Spring Data repository *interfaces* (extending `JpaRepository`/`CrudRepository`) are registered automatically by `@EnableJpaRepositories` — do NOT write a `@Bean` method for one.
- Hand-written adapter *classes* that implement a `port/` interface (e.g. one combining several repositories, or wrapping `JdbcTemplate`) carry no `@Component`/`@Repository` annotation and are wired explicitly via `@Configuration` + `@Bean`, same as services.
- `@EnableJpaRepositories` belongs on a `@Configuration` class in `config/` (e.g. `PersistenceConfig`), pointed at the `persistence/` package: `@EnableJpaRepositories(basePackages = "ro.vspac.<service>.persistence")`.
- `@Transactional` belongs on the persistence adapter implementation method, not on the port interface and not on the service. Use `@Transactional(readOnly = true)` for query-only methods.
