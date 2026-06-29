# Architecture: Hexagonal + Pragmatic DDD (Spring Boot)

This document describes the baseline architecture for bounded contexts in this codebase. It is a pragmatic adaptation of hexagonal (ports & adapters) architecture combined with light DDD — not a purist implementation. Where we deviate from "by the book" hexagonal/DDD, the deviation and its reasoning are called out explicitly.

See `doc/adr/` for individual decision records; this document is the consolidated reference they point back to.

## Core principle

Only the **domain** layer is required to be framework-free. The **application** layer is allowed to depend on Spring (`@Service`, `@Transactional`, `@Component`) — this is a Spring Boot application, and fighting the framework at every layer for the sake of purity is not worth the cost. The boundary we actually enforce is: domain has zero knowledge of Spring, persistence, or any adapter.

This is a mono-repo hosting a few of microservices. Each microservice is its own deployable and its own bounded context — the service boundary *is* the context boundary. The layering described below (domain/application/adapter) applies **within** each service. Whether each service is its own Gradle module, or several services share a build module, is a build-tooling decision orthogonal to this document; it does not change the internal package layering of any individual service.

A `shared`/common package, if one exists in the mono-repo, must stay **build-time only** — shared Gradle conventions, a shared ArchUnit test base, shared lint config. It must not become a shared business-logic dependency (e.g. shared domain value objects or entities) consumed by more than one service's domain layer. That couples services' release cycles through a shared library and defeats the point of having separate services. If duplication across services becomes painful, that is a problem to solve via API contracts (OpenAPI/proto-generated DTOs), not a shared domain JAR.

Not every context needs the full hexagonal treatment. A thin CRUD context (e.g. static lookup/reference data) with no real invariants and a single adapter is overhead-positive with plain layered design (controller → service → Spring Data repo → JPA entity, no domain model). Reserve the full hexagonal structure below for contexts with real invariants, multiple adapters (e.g. REST + Kafka + an external API), or where outbox/eventing is involved.

## Diagram

```mermaid
flowchart TB
    subgraph adapterIn["adapter.in"]
        Web["web (TransferController, DTOs)"]
    end

    subgraph application["application"]
        Service["service: ExecuteTransferService (@Service @Transactional)"]
        QueryPort["port.out: TransferQueryPort"]
        EventPort["port.out: DomainEventPublisher"]
        AccountPort["port.out: AccountServiceClient"]
    end

    subgraph domain["domain (zero framework deps)"]
        Model["model (Transfer, Money, AggregateRoot)"]
        RepoPort["TransferRepository (save/findById/nextId only)"]
    end

    subgraph adapterOut["adapter.out"]
        Persistence["persistence (TransferJpaEntity, RepositoryAdapter)"]
        Query["persistence.query (projections, bypasses domain)"]
        Events["events (Spring publisher today, outbox later)"]
        AccountClient["accountservice (calls account-service to debit/credit)"]
    end

    Web --> Service
    Service --> Model
    Service --> RepoPort
    Service --> QueryPort
    Service --> EventPort
    Service --> AccountPort
    Persistence -->|implements| RepoPort
    Query -->|implements| QueryPort
    Events -->|implements| EventPort
    AccountClient -->|implements| AccountPort
```

## Folder structure

```
com.hexabank.transfer                      # transfer-service — its own deployable, its own bounded context
├── domain/
│   ├── model/
│   │   ├── Transfer.java
│   │   ├── AggregateRoot.java
│   │   ├── TransferId.java
│   │   └── Money.java
│   ├── event/
│   │   ├── TransferCompleted.java
│   │   └── TransferFailed.java
│   └── TransferRepository.java         # save/findById/nextIdentity ONLY
│
├── application/
│   ├── port/out/
│   │   ├── TransferQueryPort.java      # history/listing queries, returns DTOs
│   │   ├── DomainEventPublisher.java
│   │   └── AccountServiceClient.java   # calls account-service to debit/credit
│   └── service/
│       └── ExecuteTransferService.java # no port.in interface, direct class
│
├── adapter/
│   ├── in/web/
│   │   ├── TransferController.java
│   │   ├── dto/
│   │   └── TransferWebMapper.java      # MapStruct
│   └── out/
│       ├── persistence/
│       │   ├── TransferJpaEntity.java
│       │   ├── SpringDataTransferRepository.java
│       │   ├── TransferRepositoryAdapter.java
│       │   ├── TransferPersistenceMapper.java  # MapStruct
│       │   └── query/
│       │       └── TransferQueryAdapter.java   # implements TransferQueryPort, projections
│       ├── events/
│       │   └── SpringDomainEventPublisherAdapter.java
│       └── accountservice/
│           └── AccountServiceClientAdapter.java  # implements AccountServiceClient
│
├── infrastructure/
│   └── config/                          # this service's own config, NOT shared across services
│       └── WebClientConfig.java
└── TransferServiceApplication.java
```

## Decisions and reasoning

### 1. Domain is framework-free; application is not

**Decision:** `domain` package has zero dependency on Spring, `jakarta.persistence`/`javax.persistence`, or any adapter. `application` may use Spring annotations freely.

**Why:** The payoff of hexagonal architecture is testable, dependency-free business logic — that's entirely a domain-layer property. Forcing the application layer to also avoid Spring (e.g. hand-rolling DI or transaction demarcation) adds real cost (more code, more places to get wrong) for no corresponding gain, since we are never going to swap out Spring at that layer in practice.

**Enforced by:** ArchUnit rules `domain_has_no_framework_deps` and `application_has_no_persistence_deps`.

### 2. One microservice = one bounded context; layering enforced by package, not by module, within each service

**Decision:** Each microservice in this mono-repo is its own bounded context. Within a given service, the domain/application/adapter layers live as packages, not as separate Gradle modules. ArchUnit enforces the layering boundaries that a module system would otherwise enforce, scoped per service.

**Why:** Module splitting is a one-way cost paid immediately (build complexity, slower local builds, cross-module versioning) for a benefit (hard compiler-level boundary) that the internal layers of a single service rarely need — the service itself is already the deployability/independence boundary. ArchUnit gives equivalent boundary enforcement within a service at a fraction of the setup/maintenance cost, and is trivially reversible — extracting a module later, if a service's internal layers genuinely need it, doesn't require undoing anything.

**Out of scope for this document:** resilience patterns for cross-service calls (timeouts, circuit breakers), consumer-driven contract testing, and event schema versioning across service boundaries are real concerns in a multi-service mono-repo, but are operational/cross-cutting rather than structural — they belong in separate documentation, not in this per-service architecture description.

### 3. Domain repository port is small (lifecycle only); read/report queries live elsewhere

**Decision:** `domain.TransferRepository` exposes only aggregate lifecycle operations (not an exhaustive list): `save`, `findById`/`load`, `nextIdentity`. Anything shaped by filtering, pagination, sorting, or reporting needs (e.g. "list a customer's transfer history") lives in `application.port.out.TransferQueryPort`, implemented in `adapter.out.persistence.query`, and returns DTOs/projections — never the domain `Transfer` model.

**Why:** A method like `findByStatusAndCreatedAtBetween(status, from, to, pageable)` is not domain language — it's a query shape driven by a UI screen or a report. Putting it on the domain repository port leaks adapter/UI concerns into the domain interface, and every new filter requirement then forces a domain-layer change. Splitting the port also means read paths don't pay the cost of hydrating a full aggregate when all that's needed is a flat row for display.

### 4. Separate JPA entity from domain entity, but only where it earns its cost

**Decision:** Aggregates with real invariants get a dedicated domain model (plain POJO) separate from the JPA entity, connected via a mapper. Contexts without meaningful invariants (reference/lookup data) can skip the domain model and adapter split entirely — controller → service → Spring Data repo → JPA entity directly.

**Why:** The classic hexagonal failure mode is applying the same ceremony to every context regardless of whether it has any business rules to protect. Reserve the structural cost for aggregates that actually benefit from it.

**Trade-off accepted:** maintaining two object graphs means two mappers per aggregate (domain↔web, domain↔persistence), which is real, ongoing maintenance surface.

**Mitigation:** Use MapStruct for both mapper directions rather than hand-written mappers. Hand-written mappers silently drop fields on schema changes with no compile-time signal; MapStruct generates compile-time-checked mapping code and fails the build on unmapped fields (configurable strictness), which is a meaningfully smaller error surface for very little setup cost.

### 5. `port.in` (use case interfaces) are skipped by default

**Decision:** Controllers call application service classes (e.g. `ExecuteTransferService`) directly. A `port.in` interface is introduced only when a use case genuinely needs multiple implementations or strict interface-based mocking in tests — not speculatively.

**Why:** An interface with exactly one implementation that will only ever have one implementation is pure navigation overhead — every "go to definition" hits the interface first, then requires a second jump to the real code. Mixing "sometimes there's an interface, sometimes not" across a codebase is worse than consistently having none, because readers can't predict which they'll find. We chose consistently-none as the default, with an explicit escape hatch.

### 6. Component scanning by default; explicit `@Configuration` only at integration boundaries

**Decision:** Our own adapters and services use stereotype annotations (`@Service`, `@Component`, `@Repository`) and rely on classpath scanning. Explicit `@Configuration` + `@Bean` classes are reserved for: classes we don't own (3rd-party SDK/HTTP clients), conditional/profile-based wiring, multiple beans of the same interface needing qualifiers, or non-trivial construction logic. These live in a single global `infrastructure/config` package — no per-context `config/` package.

**Why:** For code we own, the stereotype annotation sits next to the class it wires, so "is this bean managed, and how" is answerable by reading the class itself — no extra file to find. Explicit configuration earns its keep specifically where scanning *can't* work (we don't own the class) or scanning's defaults aren't expressive enough (conditions, qualifiers).

### 7. Domain events: in-process publisher port, designed for a later outbox swap

**Decision:** Aggregates accumulate events internally (`AggregateRoot.raise(...)` / `pullEvents()`) without depending on Spring. For example, `Transfer.complete()` calls `raise(new TransferCompleted(...))`. The application service pulls events after a successful operation and publishes them through `application.port.out.DomainEventPublisher`. The first implementation (`adapter.out.events.SpringDomainEventPublisherAdapter`) wraps Spring's `ApplicationEventPublisher`.

**Why:** This keeps the domain model free of any eventing framework while giving the application layer a single seam for "what happens to events after they're raised." The publisher is a port specifically so the *mechanism* can change without touching domain or application code.

**What this enables later (not implemented yet):** if/when transactional delivery guarantees are needed (e.g. publishing must not succeed unless the originating DB write also succeeded, and vice versa), the same port can be re-implemented as an outbox-writing adapter — write the event row to an `outbox` table in the same transaction as the aggregate save, with a separate poller or CDC process shipping rows to Kafka/etc. asynchronously. Because the swap happens entirely inside `adapter.out.events`, domain and application code require zero changes when this lands. This is also where idempotency-key handling for inbound POST requests would naturally slot in later — as a small port (e.g. `IdempotencyStore.tryReserve(key)`) checked at the start of the relevant application service method — without requiring any change to the layering described here.

### 8. Cross-table and cross-context reads

**Decision:** A query that joins tables within the *same* bounded context (= same service, same DB) is implemented as a single SQL/JPQL join inside the relevant query adapter (e.g. `TransferQueryAdapter` joining `transfers` and `delivery_attempts`-style child tables within `transfer-service`'s own schema). A query that needs data owned by a *different* bounded context (a different service, with its own DB) is implemented by having the adapter call that other context's own query port/API — e.g. `transfer-service` calling `account-service` for account holder details on a transfer-history screen — never by joining across schemas directly.

**Why:** Same-context joins are an implementation detail of a single service's own tables and carry no architectural risk. Cross-context joins at the SQL level are impossible anyway (separate DB per service) and would couple services' schemas directly if attempted, defeating the purpose of having separate services — a schema change in one service would silently break queries in another.

**What this enables later (not implemented yet):** if a cross-context composed read becomes a hot path and the live fan-out (multiple calls to other services per request) becomes a performance or coupling problem, the next step is a materialized read model — a dedicated denormalized table (e.g. `transfer_detail_view`) kept in sync via the same domain-event infrastructure described in decision 7 (a projector subscribes to `TransferCompleted`, account-related events, etc. and updates the view table). The query adapter then becomes a single flat `SELECT` against that view instead of a live composition. This should be built only once fan-out cost is actually measured and found to matter — not speculatively. (Resilience concerns for the live cross-service call itself — timeouts, circuit breakers — are out of scope for this document per decision 2.)

## ArchUnit enforcement

```java
@AnalyzeClasses(packages = "com.hexabank", importOptions = ImportOption.DoNotIncludeTests.class)
class HexagonalArchitectureTest {

    @ArchTest
    static final ArchRule domain_has_no_framework_deps = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("org.springframework..", "jakarta.persistence..", "javax.persistence..");

    @ArchTest
    static final ArchRule application_has_no_persistence_deps = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("jakarta.persistence..", "javax.persistence..");

    @ArchTest
    static final ArchRule domain_does_not_depend_on_application_or_adapter = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("..application..", "..adapter..");

    @ArchTest
    static final ArchRule application_does_not_depend_on_adapter = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat()
            .resideInAPackage("..adapter..");

    @ArchTest
    static final ArchRule adapter_in_does_not_depend_on_adapter_out = noClasses()
            .that().resideInAPackage("..adapter.in..")
            .should().dependOnClassesThat()
            .resideInAPackage("..adapter.out..");

    @ArchTest
    static final ArchRule adapter_out_does_not_depend_on_adapter_in = noClasses()
            .that().resideInAPackage("..adapter.out..")
            .should().dependOnClassesThat()
            .resideInAPackage("..adapter.in..");
}
```
