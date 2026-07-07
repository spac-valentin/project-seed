---
description: Test classification, structure, and library conventions
paths:
  - "**/src/test/**/*.java"
  - "**/src/archTest/**/*.java"
---

## Libraries

JUnit 5, AssertJ, Mockito, Testcontainers (real PostgreSQL / Pub/Sub emulator), WireMock (external HTTP stubs), Cucumber (BDD), ArchUnit, Instancio (test data generation).

## Classification by location

| Type | Location | Infra |
|------|----------|-------|
| Unit | `src/test/.../<feature>/` | None — no Spring context |
| Integration | `src/test/.../integration/` | Testcontainers (full Spring context) |
| Architecture | `src/archTest/.../architecture/` | None — own source set, run via `./gradlew <service>:archTest` (part of `check` and `scripts/lint.sh`) |
| BDD | `src/test/.../bdd/` | As needed |

## Structure

- Given / When / Then sections in every test method.
- Unit tests must not start a Spring context — instantiate services manually, inject mocked outbound ports.
- Controller unit tests use `@WebMvcTest(FooController.class)` + `MockMvc`. Use `@SpringBootTest` only for full end-to-end integration tests.
- Integration tests use `@SpringBootTest` + `@Testcontainers`/`@Container`. Do not annotate integration tests with `@Transactional` — let each test commit real data and clean up in `@AfterEach`.
- Test class naming: unit tests → `<ClassName>Test` (singular); integration tests → `<ClassName>IntegrationTest`.
- Descriptive test names: `shouldReturnOrder_whenOrderExists()`, never `test1()`.
- One logical outcome per test — multiple `assertThat()` calls are fine when they all verify the same result object (e.g., asserting multiple fields on a returned order). Prefer multiple small tests over one giant test.
- Generate test data with **Instancio**, not hand-built fixtures, unless a shared builder/fake/mother exists in `shared/test-fixtures/`.
- Mock at the boundaries only (outbound ports in service tests, services in controller tests). Never mock domain objects, records, or value objects.
- **Tests ship with their code**: when implementing in layers, tests for a layer's production code belong in that same layer commit — never deferred to a later layer. Each layer commit must leave the system fully testable and green. If the task breakdown splits code from its tests across layers, consolidate them into the layer where the production code lands.
- **Coverage is a hard gate**: `jacocoTestCoverageVerification` (wired into `./gradlew check` by the root `build.gradle`) fails the build below 70% line coverage. Entry-point `*Application` classes, `config/` wiring, and generated MapStruct `*MapperImpl` classes are excluded from the measurement; everything else counts. The gate is skipped only while a module has no tests at all.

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
