## Why

Hexabank is a banking reference implementation that demonstrates hexagonal architecture, event-driven patterns, service-to-service resilience, and observability across four microservices — giving the project a concrete, end-to-end showcase of every architectural pattern the codebase is designed to illustrate.

## What Changes

- **New service: account-service** — Hexagonal CRUD for bank accounts plus atomic debit/credit with pessimistic locking and idempotency key support. Single source of truth for balances.
- **New service: transfer-service** — Orchestrates internal (synchronous + Resilience4j) and external (async saga via Pub/Sub) transfers. Owns the saga state machine and the transactional outbox.
- **New service: notification-service** — Consumes `transfer-events` from Pub/Sub; routes to user's preferred channel(s); tracks delivery with retry; writes an immutable compliance audit trail. Pluggable sender adapters swapped via Spring profiles.
- **New service: payment-gateway-service** — Thin gateway to a simulated external payment rail; translates instructions, publishes settlement results via outbox→Pub/Sub; holds no saga state.
- **Helm umbrella chart** (`helm/hexabank/`) — Single `helm install` brings up all four services, four PostgreSQL StatefulSets, Pub/Sub emulator, Prometheus, and Grafana on OrbStack K8s.
- **ADRs** — Six architecture decision records covering outbox vs CDC, idempotent consumers, saga orchestration vs choreography, Resilience4j ordering, OrbStack K8s vs docker-compose, and Helm umbrella vs Kustomize.
- **Observability** — SLF4J + JSON Logback, OpenTelemetry auto-instrumentation, `X-Correlation-ID` propagation, Micrometer→Prometheus, preconfigured Grafana dashboards.

## Capabilities

### New Capabilities

- `account-management`: REST CRUD for bank accounts; atomic debit/credit with `SELECT FOR UPDATE`; idempotency key enforcement; single balance authority
- `internal-transfer`: Synchronous transfer between accounts in the same ledger via `POST /transfers/execute` on account-service; Resilience4j bulkhead→circuit-breaker→retry→timeout stack in transfer-service
- `external-transfer-saga`: Orchestrated saga for cross-bank transfers; transfer-service state machine (INITIATED→DEBITED→SUBMITTED→COMPLETED/COMPENSATED/REQUIRES_MANUAL_REVIEW); compensation on payment failure
- `notification-delivery`: Pub/Sub `transfer-events` consumer; preference-based channel routing; quiet-hours queuing; exponential-backoff retry with `DeliveryAttempt` records; immutable `AuditEntry` compliance trail; pluggable `MessageSender` (fake/prod adapters)
- `payment-gateway`: Thin payment rail adapter; accepts instruction from transfer-service; publishes `PaymentSettled`/`PaymentFailed` via transactional outbox; idempotency key on instruction submission
- `hexabank-infra`: Helm umbrella chart; PostgreSQL StatefulSets (one per service); Pub/Sub emulator; Prometheus scrape config; Grafana dashboards; OrbStack K8s namespace `hexabank`

### Modified Capabilities

- `hello-endpoint`: No requirement change — existing smoke-test endpoint retained; account-service module extended to host account-management capability alongside it

## Impact

**New modules:** `transfer-service`, `notification-service`, `payment-gateway-service` (new Gradle subprojects + Helm subcharts)

**Extended module:** `account-service` — gains `/accounts`, `/accounts/{id}/debit`, `/accounts/{id}/credit`, and `/transfers/execute` + `/transfers/execute-debit` + `/transfers/execute-credit` endpoints on top of the existing `/api/v1/hello`

**New top-level directories:** `helm/hexabank/` (umbrella chart + subcharts), `docs/adr/` (ADR-001 through ADR-006), `k8s/` (namespace manifest)

**Dependencies added (per service):** Spring Data JPA, PostgreSQL driver, Spring Integration (poller), Spring Cloud GCP Pub/Sub, Resilience4j Spring Boot starter, OpenTelemetry agent, Micrometer Prometheus registry, MapStruct

**Depends on:** none — this is a greenfield addition on top of the existing `account-service` scaffold
