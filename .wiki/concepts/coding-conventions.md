---
title: "Java Coding Conventions"
type: "concept"
status: "active"
source_paths:
  - ".claude/rules/java-general.md"
  - ".claude/rules/tests.md"
  - ".claude/rules/build-gradle.md"
  - ".claude/rules/shared-modules.md"
  - ".claude/rules/git-workflow.md"
  - ".claude/rules/adr.md"
  - "docs/conventions/CONVENTIONS.md"
updated_at: "2026-06-26"
---

# Java Coding Conventions

Rules are file-pattern-scoped under `.claude/rules/` (index at
[.claude/rules/README.md](../../.claude/rules/README.md)) and load automatically when Claude Code touches a
matching file. The authoritative source documents are listed in
[docs/conventions/CONVENTIONS.md](../../docs/conventions/CONVENTIONS.md).

## Language & style

- Java 25 features encouraged (sealed types, pattern matching, records, switch expressions).
- `PascalCase` classes, `camelCase` members, `UPPER_SNAKE_CASE` constants, lowercase packages.
- Services named after the use-case, never `*Impl`. Outbound ports suffixed `Port`.
- Domain models/DTOs/VOs are immutable; `record` under 3 fields, `@Builder(toBuilder=true)` at 3+.
- `@Data`/`@Value`/`@Getter`/`@Setter` (Lombok) are checkstyle-banned — use records or explicit `@Builder`.
- `Optional` is return-type only, never a field/param/collection element (ArchUnit-banned as a field).
- `java.time` exclusively (`Instant` for domain models, UTC); legacy `java.util.Date`/`java.sql.Date/Timestamp`
  are checkstyle-banned.
- Constructor injection only; no field/setter `@Autowired`. Services/business logic are wired via
  `@Configuration`+`@Bean`, never `@Component`/`@Service` scanning (ArchUnit-enforced — see
  [[vertical-slice-architecture]]). Controllers are the one exception: they carry `@RestController` and rely
  on Spring Boot's default component scan, since Spring MVC's handler-mapping detection requires the
  annotation on the class regardless of how the bean entered the context.
- SLF4J only, never `System.out`/`System.err`/`java.util.logging`.
- Javadoc on public APIs; otherwise no comments unless the *why* is non-obvious.

## Testing

Libraries: JUnit 5, AssertJ, Mockito, Testcontainers, WireMock, Cucumber, ArchUnit, Instancio.

| Type | Location | Spring context |
|------|----------|-----------------|
| Unit | `src/test/.../<feature>/` | none |
| Integration | `src/test/.../integration/` | `@SpringBootTest` + Testcontainers |
| Architecture | `src/test/.../architecture/` | none |
| BDD | `src/test/.../bdd/` | as needed |

Given/When/Then structure, descriptive names (`shouldReturnOrder_whenOrderExists`), Instancio for test data
unless a shared fixture exists in `shared/test-fixtures/`, mock only at boundaries (ports in service tests,
services in controller tests) — never mock domain objects/records. ~70% line coverage is a guideline, not a gate.

## Gradle & dependencies

- Never hardcode `group:artifact:version` strings in `build.gradle` — declare in `gradle/libs.versions.toml`
  first, reference via `libs.<alias>`. Enforced by `scripts/check-gradle-versions.sh` (run via
  `./gradlew checkGradleVersions`, part of `scripts/lint.sh`).
- Pin via BOMs (`enforcedPlatform(...)`) for Spring Boot, JUnit, SLF4J.
- Every subproject has `dependencyLocking { lockAllConfigurations() }`; commit `gradle.lockfile` with any
  dependency change.
- Adding/replacing a framework or infra component requires an ADR (`adr-new "<title>"` inside `nix-shell`,
  see [.claude/rules/adr.md](../../.claude/rules/adr.md)).
- See [[build-quality-tooling]] for the full lint/test/check pipeline.

## Shared modules

`shared/common/` is business-agnostic utilities only (services depend on it, never the reverse). `shared/<name>`
is invisible to Gradle until it has a `build.gradle` and is registered in `settings.gradle`.

## Git workflow

Branch naming `<username>/<task-id>`. Conventional Commits enforced by `.githooks/commit-msg` (activate via
`./gradlew installGitHooks`). Allowed types: `feat`, `fix`, `docs`, `style`, `refactor`, `test`, `chore`, `ci`,
`perf`, `build`.
