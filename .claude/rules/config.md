---
description: Spring @Configuration class conventions for config/ packages
paths:
  - "**/config/**/*.java"
---

- `config/` contains only `@Configuration` classes that wire beans via `@Bean` methods. No business logic, no `@ComponentScan`, no `@SpringBootApplication`.
- One config class per functional area (e.g. `PersistenceConfig`, `MessagingConfig`, `WebConfig`). Do not put all beans in a single `AppConfig`.
- `@EnableJpaRepositories` belongs here (e.g. in `PersistenceConfig`), pointed at the `persistence/` package:
  ```java
  @EnableJpaRepositories(basePackages = "ro.vspac.<service>.persistence")
  ```
