# Hexagonal Layering (per microservice)

Full rationale: `doc/architecture.md`, ADR `doc/adr/0002-hexagonal-layering-per-service.md`.

Each microservice has its own root package (e.g. `com.hexabank.transfer`) containing `domain`, `application`, `adapter`, `infrastructure`. When adding or modifying code in a service, follow this layering:

## Layer rules

- **`domain`**: aggregates, value objects, domain events, lifecycle repository port interfaces. **Never** import `org.springframework.*`, `jakarta.persistence.*`, or `javax.persistence.*` here. Never import from `application` or `adapter`.
- **`application`**: use case services and `port.out` interfaces. May freely use Spring (`@Service`, `@Transactional`, `@Component`). Must **not** import from `adapter` or use `jakarta.persistence`/`javax.persistence` directly.
- **`adapter.in`**: inbound adapters (REST controllers, message consumers). Must **not** import from `adapter.out` directly — go through `application`.
- **`adapter.out`**: outbound adapters (persistence, messaging, external clients) implementing `application.port.out` or `domain` repository interfaces. Must **not** import from `adapter.in`.

These boundaries are enforced by an ArchUnit test (see `doc/architecture.md` → "ArchUnit enforcement"). If you add a new service or restructure packages, keep that test passing — do not work around it by changing package names to dodge the rule.

## Conventions to follow

- **Do not create `port.in` interfaces by default.** Controllers/consumers call the application service class directly (e.g. `ExecuteTransferService`). Only add a `port.in` interface when a use case genuinely needs multiple implementations or strict interface-based mocking — and call that out explicitly when you do it.
- **Prefer component scanning** (`@Service`, `@Component`, `@Repository`) for code we own. Use explicit `@Configuration` + `@Bean` only for: classes we don't own (third-party SDK/HTTP clients), conditional/profile-based wiring, multiple beans of the same interface needing qualifiers, or non-trivial construction logic. Put these in a single `infrastructure/config` package per service — do not scatter `@Configuration` classes across layers, and do not create a `config` package per bounded sub-area "just in case."
- When in doubt about whether something is domain logic or application orchestration, domain logic is the part that would still make sense with no database, no HTTP, and no Spring at all.
