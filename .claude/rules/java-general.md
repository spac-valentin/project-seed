---
description: Repo-wide Java conventions (naming, immutability, null handling, dates, exceptions, comments, logging, DI)
paths:
  - "**/*.java"
---

- Use the latest Java language features (sealed types, pattern matching, records, switch expressions) — Java 25.
- Naming: classes `PascalCase`; methods/variables `camelCase`; constants `UPPER_SNAKE_CASE`; packages `lowercase`.
- Services are named after the use-case, **no `Impl` suffix** (e.g. `CreateOrderService`, not `OrderServiceImpl`).
- Outbound port interfaces are suffixed with `Port` (e.g. `OrderPersistencePort`).
- Common abbreviations (`req`, `res`, `ctx`, `config`, `msg`) are fine in local variables/parameters.

## Immutability & types

- Domain models, value objects, and DTOs are immutable. Return unmodifiable collections from domain methods.
- DTOs and value objects with < 3 fields → Java `record`.
- Value objects with >= 3 fields → Add `@Builder(toBuilder = true)` on the `record`.
- Avoid `@Data`, `@Value`, `@Getter`/`@Setter` (Lombok) — use records or explicit annotations. These are checkstyle-banned.
- `Optional` is a **return type only** — never a field, method parameter, or collection element.

## Dates

- `java.time` exclusively — no `java.util.Date`, `java.sql.Date`, or `java.sql.Timestamp` (checkstyle-banned).
- `Instant` for domain models — all times are UTC. Convert to `ZonedDateTime`/`LocalDateTime` only at the adapter boundary.

## Error handling

- "Parse, don't validate": define types that make illegal state unrepresentable; validate/parse at the adapter boundary so the domain only sees well-formed types.
- Prefer unchecked exceptions. Use checked exceptions only when the caller can and should handle the condition.
- Domain-specific exceptions (e.g. `OrderNotFoundException`) extend a common base; map to an RFC 9457 Problem Details response in `@ControllerAdvice`/`@ExceptionHandler` — see [.claude/rules/controllers.md](controllers.md).
- Annotate non-null fields/params with `@NonNull` — the annotation is the contract, no redundant defensive null checks in internal code. Put it on the field itself, not on a constructor parameter.

## Dependency injection

- Constructor injection only — never field or setter injection (`@Autowired` on fields is ArchUnit-banned).
- Omit `@Autowired` when the class has a single constructor.
- Use Lombok's `@RequiredArgsConstructor` instead of hand-writing a constructor whose only logic is binding parameters to fields.
- Wire beans in `@Configuration` classes with `@Bean` methods — **no `@Component`/`@Service` scanning** (ArchUnit-banned).

## Logging

- SLF4J only (`LoggerFactory.getLogger(ClassName.class)`). Never `System.out`/`System.err` or `java.util.logging` (checkstyle/ArchUnit-banned).
- `ERROR` unrecoverable failures; `WARN` recoverable/degraded; `INFO` business events/lifecycle; `DEBUG` flow tracing.
- Do not log method entry/exit by default — only meaningful events. Use structured key-value pairs where appropriate.

## Comments

- Javadoc on public APIs (public classes, interfaces, their public methods).
- No comments elsewhere unless the **why** is non-obvious. Never describe what the code does. Never reference tickets/tasks/callers in comments — that belongs in commit messages.
