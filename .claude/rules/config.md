---
description: Spring @Configuration class conventions for config/ packages
paths:
  - "**/config/**/*.java"
---

- `config/` contains only `@Configuration` classes that wire beans via `@Bean` methods. No business logic, no `@ComponentScan`, no `@SpringBootApplication`.
- One config class per functional area (e.g. `PersistenceConfig`, `MessagingConfig`, `WebConfig`). Do not put all beans in a single `AppConfig`.
