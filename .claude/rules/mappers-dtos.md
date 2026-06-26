---
description: MapStruct mapper and request/response DTO conventions
globs:
  - "**/*Mapper.java"
  - "**/*Request.java"
  - "**/*Response.java"
alwaysApply: false
---

Source: [docs/conventions/CODING.md § Mapping](../../docs/conventions/CODING.md#mapping), [AGENTS.md § Architecture](../../AGENTS.md#architecture--vertical-slices-with-pure-domain)

- Use **MapStruct** for all DTO-to-domain and entity-to-domain mapping — no hand-written mapping boilerplate.
- DTO mapper interfaces live in the feature package; entity mapper interfaces live in `persistence/`.
- Request/response DTOs are Java `record`s and live in the feature package — they never leak into the domain `model/`.
