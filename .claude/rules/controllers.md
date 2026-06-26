---
description: REST controller conventions
globs:
  - "**/*Controller.java"
alwaysApply: false
---

Source: [docs/conventions/CODING.md § API Design](../../docs/conventions/CODING.md#api-design)

- Controllers call services directly — no inbound port interface unless multiple adapters invoke the same use-case.
- Follow RESTful resource-oriented patterns. Version via path: `/api/v1/orders`.
- Use HTTP methods/status codes correctly (`201 Created`, `204 No Content`, `404 Not Found`, etc.).
- Return the resource directly on success — no response envelope.
- On failure, return the standard error shape:
  ```json
  { "code": "ORDER_NOT_FOUND", "message": "Order with id 42 does not exist", "details": [] }
  ```
- Use Spring's `Pageable` in controllers (not in the domain layer) for pagination.
- All APIs must have OpenAPI documentation via `springdoc-openapi`; annotate with `@Operation`, `@ApiResponse`, `@Schema` where auto-generated docs are insufficient. Spec at `/v3/api-docs`, UI at `/swagger-ui.html`.
- Constructor injection only; no `@Component`/`@Controller`/`@RestController` scanning — wire via `@Configuration` + `@Bean`.
