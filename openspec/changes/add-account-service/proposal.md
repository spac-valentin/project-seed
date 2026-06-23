## Why

The project-seed mono-repo has no banking domain service yet. The first vertical capability the platform needs is a service that owns customer bank accounts: opening, closing, freezing, balance queries, deposits, withdrawals, corrections, and the audit trail behind them. Banking correctness is non-negotiable — every money movement must be atomic, durable, replayable, and reconcilable. A first-class `account-service` establishes the correctness baseline (append-only ledger, idempotent mutations, transactional outbox) that subsequent services (payments, cards, statements, fraud) will depend on.

## What Changes

- New Spring Boot 4.1 microservice module `services/account-service/` following the vertical-slice + pure-domain conventions defined in [ADR-0002](../../../docs/adr/0002-pragmatic-vertical-slice-architecture.md).
- REST API under `/api/v1/accounts` covering: open, get, list, close, freeze, unfreeze, PATCH (`overdraftLimit`, `displayName`), credit, debit, reversal, and ledger-entry listing (cursor pagination).
- Append-only `ledger_entry` table as the source of truth; cached `balance_minor` column on `account` updated in the same transaction under pessimistic `SELECT … FOR UPDATE`.
- Per-account monotonic `seq_no` assigned inside the locked critical section — drives deterministic statement ordering, cursor pagination, event-stream gap detection, and reconciliation chain validation.
- `Idempotency-Key` header required on every mutating endpoint; backed by an `idempotency_record` table scoped by `(principal, key)` with 24h TTL plus a `UNIQUE(account_id, idem_key)` constraint on `ledger_entry` for credit/debit/reversal.
- Account lifecycle: `OPEN ⇄ FROZEN`, `OPEN → CLOSED`, `FROZEN → CLOSED` (terminal). Freeze permits credits, blocks debits. Close requires `balance_minor == 0`.
- Single-currency-per-account (immutable, ISO-4217). Storage uses `BIGINT` minor units; wire shape is `{"amount":"100.00","currency":"EUR"}` with the decimal scale validated against `Currency.getDefaultFractionDigits()`.
- Per-account configurable overdraft limit (`overdraft_limit_minor`), settable at open and modifiable via PATCH. DB `CHECK (balance_minor >= -overdraft_limit_minor)` as a backstop.
- Flat 10% APR overdraft interest, posted via a strategy port (`OverdraftInterestStrategy`) so the rate model can evolve independently. Act/365 daily accrual, monthly posting on the 1st of each month at 00:05 UTC, idempotency-keyed `interest:<account>:<YYYY-MM>`.
- Reversal endpoint posts an immutable counter-entry referencing the original via `correlation_id`. Reversal that would breach overdraft is **allowed** (correction wins) and emits a warning event.
- Transactional outbox writes events in the same transaction as the ledger update; an `@Scheduled` poller publishes to Pub/Sub with at-least-once delivery and a DLQ. Event envelope carries `eventId`, `eventType`, `schemaVersion`, `aggregateId`, `seqNo`, `occurredAt`, and per-type `data`.
- Nightly `@Scheduled` reconciliation job: verifies `sum(signed_amount) == balance_minor` per account **and** validates the ledger chain (`balance_after[n] == balance_after[n-1] + signed_amount[n]`); emits a metric + alert on any drift, never auto-corrects.
- Service-level configurable per-operation caps (`max_single_credit_minor`, `max_single_debit_minor`) to prevent fat-finger and trivial abuse before a real anti-fraud component lands.
- Trust the upstream `X-Principal` header for actor identity and idempotency scope. No authn/authz in this service in v1.
- Stub `CustomerPort` that always returns "valid" for v1 — port surface lets a real customer-service integration plug in without touching feature code.
- New ADR documenting the deliberate divergence from the project-wide `Pageable` convention: cursor pagination is required for ledger/statement endpoints (see [CODING.md § Pagination](../../../docs/conventions/CODING.md#pagination) for the rule this carves out).
- New entries in `gradle/libs.versions.toml`: Spring Data JPA starter, Flyway, Spring Cloud GCP Pub/Sub, Spring Boot AOP starter, Micrometer Tracing bridge.
- Architectural rules enforced via ArchUnit (per-service test from the project template) and existing Checkstyle/Spotless gates.
- Deferred items captured in [openspec/notes/account-service-deferred.md](../../notes/account-service-deferred.md) — explicitly OUT of v1: two-phase debit (authorize/capture/void), dormancy/escheatment, joint accounts, external account number / IBAN, GDPR erasure, AML/sanctions, fraud velocity rules, ETag concurrency on PATCH, joint-owner permissions, reopen-closed, hard-delete retention policy.

## Capabilities

### New Capabilities

- `account-management`: Account aggregate lifecycle and metadata — open, get, list, freeze/unfreeze, close, PATCH (`overdraftLimit`, `displayName`), account-level invariants (single immutable currency, lifecycle transitions, close-with-zero-balance rule), event emission for lifecycle changes.
- `ledger`: Append-only ledger entries, per-account monotonic `seq_no`, immutable rows, credit/debit/reversal operations, cached balance maintained under pessimistic lock, DB-level non-negative-balance backstop, ledger-entry read with cursor pagination, `correlation_id` semantics for reversals.
- `idempotency`: `Idempotency-Key` header contract on all mutating endpoints, `idempotency_record` storage with `(principal, key)` scope and 24h TTL, replay semantics (cached response on same body, conflict on differing body, in-flight rejection), ledger-level `UNIQUE(account_id, idem_key)` constraint, hourly cleanup job.
- `overdraft-interest`: `OverdraftInterestStrategy` port + flat-rate (10% APR) implementation, act/365 daily accrual model, monthly posting job (1st of month at 00:05 UTC), interest-entry idempotency key format `interest:<account>:<YYYY-MM>`, INTEREST ledger entry type.
- `outbox-events`: Transactional outbox table written in the same DB transaction as state changes, `@Scheduled` Pub/Sub publisher with `SELECT FOR UPDATE SKIP LOCKED` batching, DLQ for exhausted retries, event envelope schema (`eventId`, `schemaVersion`, `aggregateId`, `aggregateSeqNo`, `occurredAt`, `data`), event-type catalog (`account.opened`, `account.frozen`, `account.unfrozen`, `account.closed`, `account.closed_with_residual`, `account.credited`, `account.debited`, `account.reversed`, `account.reversal_overdraft_breach`, `account.interest_charged`, `account.overdraft_limit_changed`, `account.display_name_changed`), per-account ordering guarantee via `aggregateSeqNo` (a per-account event sequence distinct from the ledger-chain `seqNo`), 7-day post-publish retention.
- `reconciliation`: Nightly `@Scheduled` job validating `sum(ledger) == balance_minor` per account and ledger chain integrity, metrics + alerting on drift, read-only (never auto-corrects).

### Modified Capabilities

<!-- None — the openspec/specs directory is empty; this is the first capability set in the repo. -->

## Impact

- **New module**: `services/account-service/` (Spring Boot application) wired into `settings.gradle`.
- **New shared additions** likely: `shared/common/` may gain a `Money` value object (single-currency, minor-units) and a `Currency` value type if reused later; otherwise the type lives in `services/account-service/model/`.
- **New libraries** added to `gradle/libs.versions.toml`: `spring-boot-starter-data-jpa`, `flyway-core`, `spring-cloud-gcp-pubsub` (or chosen Pub/Sub starter), `spring-boot-starter-aop`, `micrometer-tracing-bridge-otel` (if not transitively present), `lombok` already pinned.
- **Database**: new Postgres schema owned by `account-service` containing `account`, `ledger_entry`, `idempotency_record`, `outbox`. Flyway scripts under `src/main/resources/db/migration/`.
- **Messaging**: new Pub/Sub topic `account.events.v1` (or equivalent) plus a DLQ topic; topic naming to be confirmed during ADR pass.
- **APIs**: net-new REST surface under `/api/v1/accounts`; OpenAPI auto-published at `/v3/api-docs` and Swagger UI at `/swagger-ui.html` per [CODING.md § Documentation](../../../docs/conventions/CODING.md#documentation).
- **Conventions**: new ADR (cursor pagination for ledger endpoints) authored before merge.
- **Operations**: requires Postgres (Hikari defaults) and Pub/Sub broker availability; new Micrometer metrics (`account.credit.count`, `account.debit.count`, `account.balance.drift.gauge`, `outbox.lag.gauge`, `outbox.publish.duration`, `idempotency.replay.count`, `reconciliation.drift.gauge`).
- **No impact** on existing services — there are none. Existing shared modules (`shared/common`, `shared/test-fixtures`) gain consumers but no API breaks.
