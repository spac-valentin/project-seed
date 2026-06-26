---
description: Domain exception and @ControllerAdvice conventions
paths:
  - "**/exception/**/*.java"
  - "**/*ControllerAdvice.java"
  - "**/*Exception.java"
---

- Domain exceptions live in `exception/` (top-level under the service root), not inside feature packages.
- Exception: if an exception is only ever thrown by a single feature and no other feature will plausibly throw or catch it (e.g. a validation error specific to one use-case), it may live in that feature package instead. Default to `exception/`; only deviate when reuse across features is clearly not applicable.
- Extend a common service-level base (e.g. `AccountServiceException extends RuntimeException`). Prefer unchecked exceptions.
- `@ControllerAdvice` classes live in `exception/` and map domain exceptions to RFC 9457 Problem Details responses using Spring's `ProblemDetail` or `ErrorResponseException`.
- One `@ExceptionHandler` method per exception type — no catch-all handlers that swallow unexpected errors silently.
- Map HTTP status codes consistently: `404 Not Found` for entity-not-found, `409 Conflict` for invariant violations, `422 Unprocessable Entity` for business rule failures, `400 Bad Request` for validation errors.
- Constructor injection only in `@ControllerAdvice` classes. Wire via `@ControllerAdvice` (component scan) — no explicit `@Bean` needed.
