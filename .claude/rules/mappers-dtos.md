---
description: MapStruct mapper and request/response DTO conventions
paths:
  - "**/*Mapper.java"
  - "**/*Request.java"
  - "**/*Response.java"
---

- Use **MapStruct** for all DTO-to-domain and entity-to-domain mapping — no hand-written mapping boilerplate.
- DTO mapper interfaces live in the feature package; entity mapper interfaces live in `persistence/`.
- Request/response DTOs are Java `record`s and live in the feature package — they never leak into the domain `model/`.
- Request/response `record`s with >= 3 fields carry `@Builder(toBuilder = true)` (consistent with `java-general.md`).
- Mapper interfaces must use `@Mapper(componentModel = "default")` (or omit `componentModel`). Instantiate via `Mappers.getMapper(FooMapper.class)` and expose as a `@Bean` in the relevant `@Configuration` class. Never use `componentModel = "spring"` — it generates `@Component`-annotated classes, violating the DI rule. Checkstyle-enforced (`NoMapStructSpringComponentModel`).
- When both Lombok and MapStruct are annotation processors, declare Lombok first: `annotationProcessor libs.lombok` before `annotationProcessor libs.mapstruct.processor`. MapStruct must see Lombok-generated getters/builder methods.
