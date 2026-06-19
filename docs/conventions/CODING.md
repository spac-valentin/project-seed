# Coding Conventions

> Follow standard Java conventions unless this document states otherwise.
> Use the latest Java language features (sealed types, pattern matching, records, switch expressions, etc.).

---

## Naming

| Element | Convention | Example |
|---------|-----------|---------|
| Classes | `PascalCase` | `OrderService` |
| Methods/variables | `camelCase` | `findActiveOrders()` |
| Constants | `UPPER_SNAKE_CASE` | `MAX_RETRY_COUNT` |
| Packages | `lowercase` | `com.projectseed.orders` |
| Feature packages | Named after the use-case | `createorder`, `cancelorder` |
| Outbound ports | Suffix with `Port` | `OrderPersistencePort` |
| Services | Named after the use-case, no `Impl` suffix | `CreateOrderService` |

Common abbreviations (`req`, `res`, `ctx`, `config`, `msg`) are acceptable in local variables and parameters.

---

## Types & Immutability

### Prefer immutability by default

- Domain models, value objects, and DTOs should be immutable.
- Return unmodifiable collections from domain methods.
- Use Java records for simple data carriers (DTOs, value objects with few fields).

### Records vs Lombok

| Use | Approach |
|-----|----------|
| DTOs | Java record |
| Value objects (< 3 fields) | Java record |
| Value objects (>= 3 fields) | `@Builder(toBuilder = true)` |
| Non-null enforcement | `@NonNull` on fields and parameters |

Avoid `@Data`, `@Value`, `@Getter`/`@Setter` — use records or explicit Lombok annotations.

### Optional

- Use `Optional` as **return types only**.
- Never use `Optional` as a method parameter, field, or collection element.

### Date and Time

- Use `java.time` exclusively — no `java.util.Date` or `java.sql.Timestamp`.
- Use `Instant` for domain models — all times are UTC.
- Convert to `ZonedDateTime` or `LocalDateTime` only at the adapter boundary when the consumer requires it.

---

## Error Handling

### Parse, don't validate

Define types that make illegal state unrepresentable. Validate and parse data at the boundary (adapter layer), so the domain only works with well-formed types.

### Exceptions

- Prefer **unchecked exceptions**.
- Use checked exceptions only when the caller can and should handle the condition.
- Define domain-specific exceptions (e.g., `OrderNotFoundException`) extending a common base.
- Map domain exceptions to HTTP status codes in `@ControllerAdvice` or `@ExceptionHandler`.

### Error responses

Return a consistent error shape:

```json
{
  "code": "ORDER_NOT_FOUND",
  "message": "Order with id 42 does not exist",
  "details": []
}
```

### Null handling

- Annotate non-null fields and parameters with `@NonNull`.
- The annotations are the contract — no additional defensive null checks in internal code.

---

## Dependency Injection

- **Constructor injection only** — never field or setter injection.
- Omit `@Autowired` when the class has a single constructor.
- Wire beans in `@Configuration` classes with `@Bean` methods — avoid `@Component`/`@Service` scanning.
- Use Spring profiles and environment variables for environment-specific configuration.

---

## API Design

### REST

- Follow RESTful resource-oriented patterns.
- Version via path: `/api/v1/orders`.
- Use HTTP methods and status codes correctly (`201 Created`, `204 No Content`, `404 Not Found`, etc.).
- Return the resource directly on success — no envelope.
- Return the standard error shape (above) on failure.

### Mapping

- Use **MapStruct** for all DTO-to-domain and entity-to-domain mapping.
- Mapper interfaces live in the feature package (for DTOs) or in `persistence/` (for entities).

### Documentation

- All APIs **must** have OpenAPI documentation.
- Use `springdoc-openapi` to generate the OpenAPI spec automatically from code.
- Annotate controllers with `@Operation`, `@ApiResponse`, and `@Schema` where the auto-generated docs are insufficient.
- The OpenAPI spec must be available at `/v3/api-docs` and Swagger UI at `/swagger-ui.html`.

### Pagination

- Use Spring's `Pageable` in controllers and repositories.
- Do **not** leak `Pageable` into the domain layer — convert to domain-level abstractions if needed.

---

## Logging

- Use SLF4J (`LoggerFactory.getLogger(ClassName.class)`).
- Never `System.out.println`.
- Log what aids debugging and demonstrates normal functioning:

| Level | Use for |
|-------|---------|
| `ERROR` | Unrecoverable failures, unhandled exceptions |
| `WARN` | Recoverable issues, degraded operation |
| `INFO` | Business events, normal lifecycle milestones |
| `DEBUG` | Detailed flow tracing, variable state |

- Do not log method entry/exit by default — only log meaningful events.
- Use structured key-value pairs in messages where appropriate.

---

## Comments & Documentation

- **Javadoc on public APIs** (public classes, interfaces, and their public methods).
- No comments elsewhere unless the **why** is non-obvious.
- Never comment what the code does — use clear names instead.
- Never reference tickets, tasks, or callers in comments — those belong in commit messages.

---

## Testing

### Test Libraries

| Library | Purpose |
|---------|---------|
| **JUnit 5** | Test framework |
| **AssertJ** | Fluent assertions |
| **Mockito** | Mocking in unit tests |
| **Testcontainers** | Real PostgreSQL / Pub/Sub emulator in integration tests |
| **WireMock** | Stubbing external HTTP services |
| **Cucumber** | BDD acceptance tests |
| **ArchUnit** | Architecture rule enforcement |
| **Instancio** | Test data generation |

### Test Classification

| Type | Location | Scope | Infra |
|------|----------|-------|-------|
| **Unit tests** | `src/test/.../<feature>/` | Services, mappers, pure logic | None — no Spring context |
| **Integration tests** | `src/test/.../integration/` | Full Spring context with real infra | Testcontainers (PostgreSQL, Pub/Sub emulator) |
| **Architecture tests** | `src/test/.../architecture/` | ArchUnit rules for domain purity | None |
| **BDD tests** | `src/test/.../bdd/` | Cucumber feature files + step definitions | As needed |

### Structure

- Use **Given / When / Then** sections in test methods:
- **Unit tests must not start a Spring context.** Instantiate services manually, inject mocked outbound ports.
- **Integration tests** use `@SpringBootTest` + Testcontainers. Use `@Testcontainers` and `@Container` annotations.
- **Test naming**: use descriptive method names — `shouldReturnOrder_whenOrderExists()`, not `test1()`.
- **One assertion concept per test** — prefer multiple small tests over one giant test.
- Shared test utilities (builders, fakes, mothers) go in `shared/test-fixtures/`.

```java
@Test
void shouldReturnOrder_whenOrderExists() {
    // given
    var order = Instancio.create(Order.class);
    when(orderPort.findById(order.id())).thenReturn(Optional.of(order));

    // when
    var result = service.getOrder(order.id());

    // then
    assertThat(result).isEqualTo(order);
}
```

### Test data

- Use **Instancio** for generating test data.

### Mocking

- Mock at the boundaries — outbound ports in service tests, services in controller tests.
- Never mock domain objects, records, or value objects.

### Coverage

- Target ~70% line coverage.
- Not enforced by build — use as a guideline, not a gate.

### Naming

- Descriptive method names: `shouldReturnOrder_whenOrderExists()`.
- One assertion concept per test.

---

## Dependencies

Version catalog rules — these are enforced by [`scripts/check-gradle-versions.sh`](../../scripts/check-gradle-versions.sh) and run as part of `scripts/lint.sh`:

- **All versions live in [`gradle/libs.versions.toml`](../../gradle/libs.versions.toml).** Never write `group:artifact:version` strings or `version "1.2.3"` blocks in any `build.gradle`.
- **Add the catalog entry first.** Declare `[versions]`, `[libraries]`, and `[bundles]` in `libs.versions.toml`, then reference as `libs.<alias>` or `libs.bundles.<name>`.
- **Pin via BOMs where possible** — use `enforcedPlatform(libs.<bom>)` for Spring Boot, JUnit, SLF4J. Individual coordinates pulled in by a BOM should be declared without a `version.ref`.
- **Lock files are mandatory.** Every subproject has `dependencyLocking { lockAllConfigurations() }` enabled in the root `build.gradle`. Commit `gradle.lockfile` alongside any dependency change.
- **Adding or replacing a framework requires an ADR.** See [CONVENTIONS.md § What requires an ADR](CONVENTIONS.md#what-requires-an-adr).

See [AGENTS.md § Dependency Management](../../AGENTS.md#dependency-management) for the matching Gradle command reference.

