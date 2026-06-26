## Context

`project-seed` is a Spring Boot 4.1 / Java 25 mono-repo with no production services yet. The architectural conventions ([ADR-0002](../../../../docs/adr/0002-pragmatic-vertical-slice-architecture.md), [.claude/rules/](../../../../.claude/rules/)) prescribe vertical-slice services with a framework-free domain, outbound port interfaces, MapStruct for DTO mapping, and a strict separation of concerns enforced by ArchUnit. `account-service` is the first service in this style. Because every later financial capability (payments, cards, statements, fraud, accounting) will read from or write into this service's contract — its REST surface, event schema, and ledger semantics — the design must be conservative, auditable, and replayable from day one. The decisions below were captured during a guided `/opsx:explore` session; deferred concerns and future-work mental notes live in [openspec/notes/account-service-deferred.md](../../notes/account-service-deferred.md).

## Goals / Non-Goals

**Goals**

- Strong banking correctness: every monetary state change is durable, atomic, immutable, and replayable.
- Idempotent mutations across the full surface (open, close, freeze, unfreeze, PATCH, credit, debit, reversal).
- Per-account total ordering of ledger entries and outbound events.
- A clean audit trail by construction (append-only ledger, `correlation_id` for reversals, actor recorded on every entry).
- Operational hygiene from day one: transactional outbox, DLQ, nightly reconciliation, metrics, tracing, and bounded resource use (lock and statement timeouts, polling intervals, retention windows).
- Adherence to project conventions (vertical-slice, pure domain, ports/adapters, MapStruct, records, `@NonNull`, Lombok rules, RFC 9457 Problem Details error handling per [.claude/rules/controllers.md](../../../.claude/rules/controllers.md), OpenAPI auto-publication).

**Non-Goals**

- Authentication / authorization (delegated to the upstream gateway; service trusts `X-Principal`).
- Customer ownership and KYC (delegated; service uses a stub `CustomerPort` always returning valid).
- Two-phase debit (authorize / capture / void) — deferred.
- Dormancy / escheatment — deferred.
- Joint accounts / multi-owner permissions — deferred.
- External account-number formats (IBAN, BBAN, etc.) — deferred.
- Multi-tenancy — single-tenant only in v1.
- AML, sanctions screening, velocity / fraud rules beyond a simple per-op max-amount cap — deferred.
- GDPR right-to-erasure mechanics — deferred (handled at customer-service tier).
- ETag / If-Match concurrency on PATCH — deferred.
- Hard-delete / retention policy — deferred.

## Decisions

### D1. Storage model — append-only ledger + cached balance

A single `ledger_entry` table is the source of truth for every monetary state change. The `account` row carries a cached `balance_minor` column maintained in the same database transaction as the ledger insert, under pessimistic locking.

**Alternatives considered.** (a) Mutable balance column with no history — rejected: loses regulatory-grade audit trail and forces reconciliation against application logs. (b) Full event-sourced aggregate with projections and snapshots — rejected as over-engineered for v1; introduces snapshotting, projection rebuild, and replay tooling that the team does not need yet.

**Why.** Append-only is the lingua franca of banking ledgers. The cached balance buys O(1) reads without compromising the immutable record. Reconciliation becomes a one-query truth check (Decision D9).

### D2. Concurrency — pessimistic `SELECT … FOR UPDATE` on the account row

Every mutating operation (credit, debit, reversal, freeze, unfreeze, close, PATCH) opens its database transaction by locking the target `account` row, then bumps the per-account event sequence (`account.next_event_seq`, see D10), assigns the next ledger `seq_no` if a ledger row is being written (D4), inserts the ledger and outbox rows, updates the cached balance where applicable, and commits.

**Alternatives considered.** (a) Optimistic locking with `@Version` — rejected: retry-on-conflict noise on hot accounts and complicates idempotency interactions. (b) Serializable isolation — rejected: unpredictable serialization-failure rate under contention; harder to reason about for ops.

**Why.** Money is the canonical case for pessimistic locking: correctness over throughput, contention is bounded per account, and the critical section is short. Combined with `lock_timeout = 5s` and `statement_timeout = 10s` (Decision D11), runaway holds cannot cascade.

### D3. Concurrency backstop — DB CHECK constraint

`ledger_entry` rows of `type ∈ {CREDIT, DEBIT}` carry a `CHECK (balance_after_minor >= -effective_overdraft_limit_minor)` constraint. The constraint references `effective_overdraft_limit_minor`, a column on the ledger row populated at insert time from the account's current `overdraft_limit_minor` inside the locked critical section (D2). The CHECK does **not** apply to `REVERSAL` or `INTEREST` rows: per D13, reversals can legitimately push the balance past the limit (corrections win over limits); per D14, interest accrues even when an account is already at or past the limit. Both bypasses are surfaced operationally — REVERSAL via the `account.reversal_overdraft_breach` warning event, INTEREST via the standard `account.interest_charged` event.

The `account.balance_minor` column does **not** carry a parallel CHECK constraint, because it tracks whatever the ledger says after the most recent entry (which may be REVERSAL or INTEREST) and the constraint cannot distinguish how the balance arrived at its current value.

**Why.** The application is the primary guardian on user-initiated CREDIT/DEBIT. A row-local DB constraint guarantees the invariant for those paths under any code path — future refactors, ad-hoc scripts, migrations. The carve-out for REVERSAL/INTEREST reflects the explicit policy decisions in D13/D14.

**Alternatives considered.** (a) CHECK referencing `account.overdraft_limit_minor` directly via subquery — rejected: Postgres CHECK constraints must be IMMUTABLE per-row; cross-table references are not supported. (b) Trigger that joins to `account` on every insert — rejected: triggers can be bypassed by replication, ad-hoc DML by superuser, or future logical-replication topologies; a row-local CHECK is enforced under every code path.

### D4. Per-account monotonic `seq_no` (ledger chain)

Assigned inside the `SELECT … FOR UPDATE` block: read `MAX(seq_no)` for the account, insert with `seq_no = max + 1`. `UNIQUE (account_id, seq_no)`.

This sequence is **used only for ledger-chain validation** (D9: `balance_after[n] = balance_after[n-1] + signed[n]`) and for cursor pagination on `GET /accounts/{id}/entries`. It does **not** drive outbound event ordering — that is the job of `aggregate_seq_no` defined in D10. For ledger events, the event payload includes the ledger row's `seqNo` so consumers that statement-render can still reconstruct ledger order.

**Alternatives considered.** (a) `posted_at` as ordering key — rejected: clock-tie nondeterminism. (b) Global sequence — rejected: contention bottleneck and no per-account guarantee. (c) Unify with event sequence — rejected: lifecycle events (freeze/unfreeze/PATCH) don't write ledger rows, so a unified counter would leave gaps in the ledger chain and break the consecutive-`seq_no` scenario.

**Why.** Drives deterministic statement ordering, cursor-pagination stability, and the reconciliation chain check.

### D5. Currency model — single currency per account, immutable

Account currency is set at open and validated against `java.util.Currency.getInstance(code)` at the controller boundary. Every entry must match. Cross-currency transfers are not in scope for v1.

**Alternatives considered.** (a) Multi-currency wallet — rejected as scope creep; complicates balance/overdraft semantics. (b) Hard-coded single currency — rejected: trivial to set right now, painful to retrofit.

**Why.** Simplest invariant that correctly models a real customer-facing account.

### D6. Money representation

- **Domain type**: `record Money(long minorUnits, Currency currency)`. Integer math everywhere — no `BigDecimal` precision drift inside the service.
- **DB columns**: `BIGINT amount_minor`, `BIGINT balance_minor`, etc.
- **Wire format**: `{ "amount": "100.00", "currency": "EUR" }`. The decimal scale must equal `currency.getDefaultFractionDigits()`; mismatch is `INVALID_AMOUNT`.

**Alternatives considered.** (a) Integer minor units on the wire — rejected: bad ergonomics for ops and humans reading logs. (b) `BigDecimal` in the domain — rejected: precision and rounding pitfalls in arithmetic-heavy paths.

### D7. Idempotency — required on every mutation

- Header: `Idempotency-Key: <opaque string, ≤255 chars>`. Recommended UUID.
- Scope: `(principal, idempotency_key)` in the `idempotency_record` table.
- TTL: 24 hours from first request.
- States: `IN_FLIGHT` while processing, `COMPLETED` once a response is recorded.
- Replay semantics:
  - Same key + same canonical request hash + `COMPLETED` → return cached response (same status, body, headers minus `Idempotency-Key`).
  - Same key + same hash + `IN_FLIGHT` → `409 Conflict` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict` (in-flight variant).
  - Same key + different hash → `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict`.
- Ledger-level backstop: `UNIQUE (account_id, idempotency_key)` on `ledger_entry` (partial, NULL allowed for system-generated entries other than the interest job, which uses its own deterministic key).
- Hourly `@Scheduled` cleanup deletes records past `expires_at`.

**Alternatives considered.** (a) Idempotency on credit/debit only — rejected: race windows on open/close/freeze/PATCH lead to double-creates and inconsistent audit trails. (b) `(account_id, key)` scope — rejected: open does not yet have an account; (principal, key) is the only consistent scope.

### D8. Lifecycle — `OPEN ⇄ FROZEN`, `OPEN → CLOSED`, `FROZEN → CLOSED`

- `FROZEN` permits credits, blocks debits with `ACCOUNT_FROZEN`.
- `CLOSED` is terminal; permits no further entries except a reversal that corrects an error discovered post-close. A post-close reversal MAY leave the account with a non-zero balance; the account stays `CLOSED` (no transition, no reopen), and the system emits an `account.closed_with_residual` event alongside the standard `account.reversed` event so an operator workflow can settle the residual (refund / write-off / escheatment / recovery case). The settlement workflow itself is out of v1 scope — see [deferred notes §16](../../notes/account-service-deferred.md).
- Close requires `balance_minor == 0`; otherwise `NON_ZERO_BALANCE_ON_CLOSE`.
- Freeze/unfreeze require a `reason` from the enum `{SUSPECTED_FRAUD, COURT_ORDER, KYC_INCOMPLETE, OPERATIONAL, OTHER}`.

**Alternatives considered.** Allow reopen of `CLOSED` — rejected (statement continuity, idem-key collision, downstream state-machine pain). Drop `FROZEN` — rejected (operationally essential).

### D9. Reconciliation — nightly, read-only, alert-only

`@Scheduled` job (default 02:00 UTC). For each account:

1. `SELECT SUM(signed_amount_minor) FROM ledger_entry WHERE account_id = X` and compare with `account.balance_minor`.
2. Stream ledger entries in `seq_no` order and assert `balance_after_minor[n] = balance_after_minor[n-1] + signed_amount_minor[n]` (chain validation).

On any drift: set `account.balance.drift.gauge` at end of run to the number of accounts observed with drift (gauge is *set*, not incremented), emit a `WARN` log with account id + observed/expected per drifted account, and increment a `reconciliation.drift.count` counter per drifted account. **Never auto-correct.** Drift always means a code bug, an unauthorized write, or storage corruption — all of which need a human.

**Alternatives considered.** Auto-correct on drift — rejected: hides bugs and weakens auditability.

### D10. Outbox + Pub/Sub

- `outbox` table written in the same DB transaction as state changes.
- Schema: `(id, event_type, schema_version, aggregate_id, aggregate_seq_no, payload jsonb, occurred_at, published_at NULL, attempt_count, last_error)`.
- Publisher: `@Scheduled` poller, 200 ms interval, batches up to 100 with `SELECT … FOR UPDATE SKIP LOCKED`. After successful publish, sets `published_at`. After N attempts (default 8), moves to DLQ topic and sets `published_at` to a sentinel.
- Event envelope: `{ eventId (UUID), eventType, schemaVersion, aggregateId, aggregateSeqNo (long), occurredAt, data }`. Consumers dedupe on `eventId` and order on `(aggregateId, aggregateSeqNo)`.
- **Per-account event sequence (`aggregate_seq_no`).** Assigned inside the `SELECT … FOR UPDATE` critical section (D2) by reading and incrementing `account.next_event_seq` (a non-null `BIGINT` on `account`, starting at `1`). Every event for an account gets the next number, covering both ledger events (`account.credited`, `.debited`, `.reversed`, `.interest_charged`, `.reversal_overdraft_breach`) and lifecycle events (`account.opened`, `.frozen`, `.unfrozen`, `.closed`, `.closed_with_residual`, `.overdraft_limit_changed`, `.display_name_changed`). Consumers process events for the same `aggregateId` in `aggregate_seq_no` order. Cross-account ordering is not guaranteed. `(aggregate_id, aggregate_seq_no)` is `UNIQUE` on `outbox`.
- **Pub/Sub ordering key.** The publisher emits every message with `aggregate_id` as the Pub/Sub ordering key, so subscribers that enable ordering-key delivery observe per-account events in publish order without buffering. On a gap, consumers fall back to the buffer-and-query pattern in the `outbox-events` capability spec.
- **Ledger-chain `seq_no`** (D4) is separate from `aggregate_seq_no` and is used only for ledger-chain validation and cursor pagination. For ledger events, the `data` payload includes the ledger row's `seqNo` so consumers can reconstruct ledger order if needed.
- Retention: published rows pruned 7 days post-publish by an `@Scheduled` cleanup.

**Alternatives considered.** (a) Debezium / CDC — rejected: introduces a runtime dependency and breaks the "service owns its events" invariant. (b) Direct publish at end-of-handler — rejected: not transactionally consistent (publish without commit, or commit without publish).

### D11. Database tuning baseline

- `lock_timeout = 5s` per connection — caps `SELECT FOR UPDATE` waits.
- `statement_timeout = 10s` — caps runaway queries.
- HikariCP defaults (pool size 10) for v1.
- Indexes:
  - `PRIMARY KEY (account_id, seq_no)` on `ledger_entry`. The PK is **composite, account-first**, deliberately: it clusters all entries for one account together on disk (good locality for statement reads and reconciliation scans), enforces per-account `seq_no` uniqueness (D4), and avoids a separate surrogate-key index that would never be queried alone. A future DBA may be tempted to "fix" this by introducing a single-column surrogate PK and demoting `(account_id, seq_no)` to a secondary unique index — that would double the index footprint and lose the clustering benefit. Do not change without revisiting D4 + the reconciliation chain-scan plan.
  - `UNIQUE (account_id, idempotency_key) WHERE idempotency_key IS NOT NULL` on `ledger_entry`.
  - `UNIQUE (correlation_id) WHERE type = 'REVERSAL'` on `ledger_entry`.
  - `INDEX (account_id, posted_at DESC)` on `ledger_entry` for filtered statement queries.
  - `INDEX (customer_id)` on `account`.
  - `UNIQUE (aggregate_id, aggregate_seq_no)` on `outbox` (event-order uniqueness).
  - `INDEX (published_at, occurred_at) WHERE published_at IS NULL` on `outbox`.
  - `INDEX (expires_at) WHERE state = 'COMPLETED'` on `idempotency_record` for cleanup.

Additional columns introduced by D3 and D10:
- `ledger_entry.effective_overdraft_limit_minor BIGINT NOT NULL` — captures the account's overdraft limit at insert time so the CHECK constraint can be row-local.
- `account.next_event_seq BIGINT NOT NULL DEFAULT 1` — per-account event sequence (D10), bumped inside the locked critical section.

### D12. Pagination — cursor for ledger endpoints, `Pageable` everywhere else

Statement / ledger-entry endpoints use opaque base64 cursors encoding the last returned `seq_no`. `GET /accounts/{id}/entries?cursor=...&limit=50` (max 200). All other list endpoints (e.g., list accounts) use Spring `Pageable` per [.claude/rules/controllers.md](../../../../.claude/rules/controllers.md).

**ADR.** Author a new ADR (`adr-new "Cursor pagination for ledger endpoints"`) documenting this carve-out before merge. Reason: page-number pagination on an append-only stream produces duplicates and skips for any client reading more than one page under write load.

**Alternatives considered.** (a) Composite `(posted_at, id)` cursor — rejected: ugly, ties under nanosecond clock collisions. (b) Stick with `Pageable` — rejected for ledger correctness.

### D13. Reversal — counter-entry with `correlation_id`

`POST /accounts/{id}/reversal` body `{ originalEntryId, reason }`. Posts a new ledger row of `type = REVERSAL`, `signed_amount = -original.signed_amount`, `correlation_id = original.id`. `UNIQUE (correlation_id) WHERE type = 'REVERSAL'` prevents double-reversal. Reversing a REVERSAL is forbidden at the service layer (re-post a fresh entry instead). Reversal that would breach the overdraft limit **is allowed** (per user decision: corrections win over limits) and emits a warning event `account.reversal_overdraft_breach`. The CHECK carve-out in D3 admits the breach at the DB layer.

**Post-close reversal.** When the original entry's account is in `CLOSED` status, the reversal MUST still succeed (corrections discovered post-close must be auditable). The account remains `CLOSED` (no transition, no reopen — D8). If the resulting balance is non-zero, the system emits an additional `account.closed_with_residual` event so an operator workflow can settle the residual. The settlement workflow is out of v1 scope (see [deferred notes §16](../../notes/account-service-deferred.md)).

**Alternatives considered.** Mutate the original row — rejected (audit trail destroyed, already-published events become lies, regulatory non-compliance).

### D14. Overdraft interest — flat 10% APR, strategy port, monthly posting

- Port: `OverdraftInterestStrategy` with a single `calculateInterest(accountId, Stream<LedgerEntry> entries, periodStart, periodEnd)` method returning `Money`. `entries` is a streaming cursor over the period (closed by the implementation via try-with-resources), not a materialized list — accounts with long histories don't blow heap on every monthly run.
- v1 impl: `FlatRateOverdraftInterestStrategy(rate = 0.10)`. Act/365 daily accrual: for each day in the period, take end-of-day balance (replay ledger up to that day's last `seq_no`); if negative, accrue `|balance| * rate / 365`. Sum across days. Round half-up to the currency's minor-unit precision.
- Schedule: `@Scheduled(cron = "0 5 0 1 * *", zone = "UTC")` — 1st of each month at 00:05 UTC.
- For each account with any overdraft activity in the prior month: post a system-generated `INTEREST` ledger entry with negative `signedAmountMinor`, `actor_id = "system:overdraft-interest"`, `idempotency_key = "interest:<accountId>:<YYYY-MM>"`. The type discriminator on the row is `INTEREST` (not `DEBIT`); the sign is what makes it debt-increasing. The CHECK carve-out in D3 permits interest to push the balance further past the overdraft limit (compounding overdraft is the point).
- FROZEN accounts accrue and are charged (debt does not pause on operational freeze). CLOSED accounts are excluded (close requires balance ≥ 0; closure ends the relationship).

**Alternatives considered.** (a) End-of-period snapshot rather than daily accrual — rejected: penalizes customers who briefly dipped negative and misrepresents the integral. (b) Hard-coded inside the service rather than a port — rejected: the user explicitly requested strategy-pattern extensibility.

### D15. Auth / actor — trust upstream `X-Principal`

The service does not authenticate. It reads `X-Principal: <id>` from every mutating request and stores it as `actor_id` on the entry and inside the idempotency-record key. Audits attribute changes to the upstream-asserted principal. Behind a trusted gateway in production; on local dev the header is set by the developer.

**Alternatives considered.** Token validation in the service — rejected for v1 (additional infra dependency, scope creep).

### D16. Customer — stub port, always-valid

`CustomerPort.validate(customerId): boolean` always returns `true` in v1. Implementation is a single bean in `config/`. A real integration plugs in by swapping the bean; service code is untouched.

### D17. Limits — service-level per-operation caps

Configurable `account-service.limits.max-single-credit-minor` and `max-single-debit-minor` (default: equivalent of 1,000,000 EUR per op, i.e. `100_000_000` minor units). Rejection code: `OVER_LIMIT`. These are not per-account, not per-customer, and not velocity-based; they are fat-finger / trivial-abuse guards until a dedicated anti-fraud service exists.

### D18. PATCH scope — `overdraftLimit`, `displayName` only

JSON Merge Patch (RFC 7396) shape. Status transitions go through dedicated `/freeze`, `/unfreeze`, `/close` endpoints — never through PATCH — to keep intent and audit trails separate. `null` on a patch field means "no change"; an empty `displayName` is rejected as `INVALID_DISPLAY_NAME`. Lowering `overdraftLimit` below the currently used overdraft (i.e., new limit < `|min(0, balance_minor)|`) is rejected as `OVERDRAFT_LOWER_THAN_USED`. Unknown JSON keys (anything other than `overdraftLimitMinor` and `displayName`) are rejected as `UNSUPPORTED_PATCH_FIELDS` — RFC 7396's "ignore unknown" is overridden in favor of strict banking conservatism. A PATCH that does not change any field still creates an idempotency record (so retries return the cached response) but emits no outbox event — there is no state change to broadcast.

### D19. Spring profiles & local dev

- `local`: docker-compose Postgres + Pub/Sub emulator.
- `test`: Testcontainers for Postgres and the Pub/Sub emulator.
- `prod`: external Postgres + GCP Pub/Sub.

### D20. Observability

Metrics via Micrometer, names and tags:

| Metric                                         | Type      | Tags                          |
|-----------------------------------------------|-----------|-------------------------------|
| `account.credit.count`                         | counter   | `currency`, `outcome`         |
| `account.debit.count`                          | counter   | `currency`, `outcome`         |
| `account.reversal.count`                       | counter   | `outcome`                     |
| `account.interest.posted.count`                | counter   | `currency`                    |
| `account.balance.drift.gauge`                  | gauge     | (none — count of drifted accounts at end of run) |
| `outbox.lag.gauge`                             | gauge     | (none — unpublished count)    |
| `outbox.publish.duration`                      | histogram | `event_type`, `outcome`       |
| `outbox.dlq.count`                             | counter   | `event_type`                  |
| `idempotency.replay.count`                     | counter   | `endpoint`                    |
| `idempotency.cleanup.purged.count`             | counter   | (none — per row purged)       |
| `idempotency.expired.backlog.gauge`            | gauge     | (none — pre-run backlog size) |
| `reconciliation.run.duration`                  | timer     | `outcome`                     |
| `reconciliation.drift.count`                   | counter   | (none — per drifted account)  |
| `reconciliation.chain.violations.count`        | counter   | (none — per chain violation)  |

Account id is intentionally **not** a metric label (high cardinality). It is a span attribute via Micrometer Tracing for per-request investigation.

**Management port segregation.** Spring actuator endpoints (`/actuator/*`) and the reconciliation manual-trigger endpoint MUST be exposed on a separate `management.server.port`, configured distinctly from the main HTTP `server.port`. The main port trusts only `X-Principal` from the upstream gateway (D15); the management port has no auth in v1 and therefore MUST NOT be Internet-reachable. Deployment infrastructure (Kubernetes service, network policy, ingress) MUST enforce that only the operator network can reach the management port.

## Risks / Trade-offs

- **Pessimistic locking on hot accounts** → throughput cap per account.
  *Mitigation*: short critical section, `lock_timeout = 5s` returns `RESOURCE_BUSY` rather than blocking forever, metrics surface contention, treasury/fee accounts can be split later.
- **At-least-once Pub/Sub delivery** → consumers may see duplicates.
  *Mitigation*: `eventId` in envelope, documented dedup contract.
- **Cached balance can drift from ledger** if a bug bypasses the locked critical section.
  *Mitigation*: DB `CHECK` constraint, nightly reconciliation chain + sum check, drift gauge alarms.
- **Cursor pagination diverges from `Pageable` convention.**
  *Mitigation*: ADR documenting the carve-out, scope limited to ledger endpoints, all other lists keep `Pageable`.
- **Trusting `X-Principal`** assumes a healthy upstream gateway.
  *Mitigation*: documented contract; ops runbook states the service must never face the public Internet directly. Future ADR can add token validation without breaking the wire shape.
- **Single currency per account** simplifies v1 but blocks multi-currency wallets.
  *Mitigation*: explicit non-goal; deferred path described in notes file.
- **Flat interest rate baked into one bean** is operationally fragile if rate must change frequently.
  *Mitigation*: `OverdraftInterestStrategy` port allows zero-downtime swap to a config-driven or data-driven impl.
- **No two-phase debit** means the service cannot front card / POS flows.
  *Mitigation*: type enum reserves `AUTH_HOLD`, `CAPTURE`, `VOID`; balance response shape leaves room for `availableBalance` alongside `currentBalance`.
- **Outbox publisher single-instance** by default could become a bottleneck.
  *Mitigation*: `SELECT … FOR UPDATE SKIP LOCKED` already enables horizontal scale; ops can run the poller on more instances when needed.

## Migration Plan

This is a new service; no data to migrate.

- **Forward roll**: deploy the service with empty tables; Flyway creates schema on startup. Pub/Sub topic `account.events.v1` and DLQ topic provisioned via existing infra tooling before the first deploy.
- **Roll back**: redeploy previous artifact (none in v1). Database schema is additive; rollback simply leaves empty tables in place.
- **Schema evolution policy**: additive-only within `schemaVersion = 1` of every event type; breaking changes bump to `schemaVersion = 2` and publish on a new topic suffix or with a version discriminator (decide at the time).

## Open Questions

- **Pub/Sub broker**: design assumes Spring Cloud GCP Pub/Sub (consistent with [AGENTS.md](../../../AGENTS.md) hints). Confirm before adding the `libs.versions.toml` entry.
- **DLQ topology**: one DLQ topic for all event types, or one per event type? Default: one DLQ topic, with `eventType` on the message attributes for filtering.
- **Reconciliation hosting**: in-process `@Scheduled` (simpler) or out-of-process worker module (cleaner separation)? Default: in-process for v1; revisit when read load grows.
- **Outbox publisher horizontal scale**: at what point do we run multiple replicas? Default: single instance until `outbox.lag.gauge` p99 exceeds a threshold to be determined operationally.
- **Account opening with `openingDeposit` and overdraftLimit > 0**: do we allow opening with a positive overdraft limit and zero deposit (i.e., immediate overdraft availability)? Default: yes — overdraftLimit can be set at open without an opening deposit.
- **JPA vs JdbcClient**: the ledger / outbox paths are SQL-heavy and benefit from explicit SQL. Default: Spring Data JPA for `account`, plain `JdbcClient` for `ledger_entry` and `outbox`. To be confirmed in the persistence-layer pull request.
