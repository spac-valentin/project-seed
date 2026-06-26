---
description: Test classification, structure, and library conventions
globs:
  - "**/src/test/**/*.java"
alwaysApply: false
---

Source: [docs/conventions/CODING.md § Testing](../../docs/conventions/CODING.md#testing), [AGENTS.md § Testing Strategy](../../AGENTS.md#testing-strategy)

## Libraries

JUnit 5, AssertJ, Mockito, Testcontainers (real PostgreSQL / Pub/Sub emulator), WireMock (external HTTP stubs), Cucumber (BDD), ArchUnit, Instancio (test data generation).

## Classification by location

| Type | Location | Infra |
|------|----------|-------|
| Unit | `src/test/.../<feature>/` | None — no Spring context |
| Integration | `src/test/.../integration/` | Testcontainers (full Spring context) |
| Architecture | `src/test/.../architecture/` | None |
| BDD | `src/test/.../bdd/` | As needed |

## Structure

- Given / When / Then sections in every test method.
- Unit tests must not start a Spring context — instantiate services manually, inject mocked outbound ports.
- Integration tests use `@SpringBootTest` + `@Testcontainers`/`@Container`.
- Descriptive test names: `shouldReturnOrder_whenOrderExists()`, never `test1()`.
- One assertion concept per test — prefer multiple small tests over one giant test.
- Generate test data with **Instancio**, not hand-built fixtures, unless a shared builder/fake/mother exists in `shared/test-fixtures/`.
- Mock at the boundaries only (outbound ports in service tests, services in controller tests). Never mock domain objects, records, or value objects.
- Target ~70% line coverage as a guideline — not a build gate.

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
