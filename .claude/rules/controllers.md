---
description: REST controller conventions
paths:
  - "**/*Controller.java"
---

- Controllers call services directly — no inbound port interface unless multiple adapters invoke the same use-case.
- Follow RESTful resource-oriented patterns. Version via path: `/api/v1/orders`.
- Use HTTP methods/status codes correctly (`201 Created`, `204 No Content`, `404 Not Found`, etc.).
- Return the resource directly on success — no response envelope.
- On failure, APIs **MUST** return [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) Problem Details — never a custom error envelope. `Content-Type: application/problem+json`.
  - Required members: `type` (a stable URI identifying the problem — e.g. `https://api.project-seed.dev/problems/order-not-found`), `title`, `status`, `detail`, `instance`. Add extension members for structured data a client needs beyond these.
  - Build responses with Spring's built-in `org.springframework.http.ProblemDetail` (or `ErrorResponseException`) returned from `@ExceptionHandler` methods in a `@ControllerAdvice` — don't hand-roll the JSON.
  - Example:
    ```json
    {
      "type": "https://api.project-seed.dev/problems/order-not-found",
      "title": "Order not found",
      "status": 404,
      "detail": "Order with id 42 does not exist",
      "instance": "/api/v1/orders/42"
    }
    ```
- Annotate `@RequestBody` parameters with `@Valid` to trigger constraint validation at the controller boundary. Validation failures propagate as `MethodArgumentNotValidException` — handle in `@ControllerAdvice` and map to a 400 Problem Details response.
- Use Spring's `Pageable` in controllers (not in the domain layer) for pagination.
- All APIs must have OpenAPI documentation via `springdoc-openapi`. Always add `@Operation(summary = ...)`. Add `@ApiResponse` only for non-2xx responses not self-evident from the method signature. Add `@Schema` only for DTOs with complex field-level constraints. Spec at `/v3/api-docs`, UI at `/swagger-ui.html`.
- The `type` URI in Problem Details responses (e.g. `https://api.project-seed.dev/problems/order-not-found`) must use the actual deployed domain. Use `about:blank` if the domain is not yet configured — Spring's `ProblemDetail` defaults to `about:blank` for the type.
- Constructor injection only. Controllers carry `@RestController` (required for Spring MVC handler-mapping detection) and are discovered via the application's default component scan, like any standard Spring Boot app — this differs from services/business logic, which are wired explicitly via `@Configuration` + `@Bean` and never carry `@Component`/`@Service`.
