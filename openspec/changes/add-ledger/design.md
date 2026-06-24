## Context

`account-service` has accounts (from [add-account-management](../add-account-management/)) but no money movement yet. This change introduces the append-only ledger — the source of truth for every monetary state change — plus credit, debit, reversal, and cursor-paginated statement endpoints. Banking correctness is non-negotiable: every money movement must be atomic, durable, immutable, idempotent, and replayable.

The pessimistic lock model and the per-account `next_event_seq` were established in [add-account-management](../add-account-management/) D2; this change reuses them and adds the ledger-chain `seq_no`.

## Goals / Non-Goals

**Goals**

- Append-only audit trail by construction.
- Per-account total ordering of ledger entries.
- Idempotent credit / debit / reversal.
- Cached balance maintained in the same TX as the ledger insert, with DB-level non-negative invariant as backstop.
- Cursor-paginated statement reads stable under concurrent writes.
- Reversal as immutable counter-entry (never mutation of the original).

**Non-Goals**

- Two-phase debit (authorize / capture / void) — deferred; `ledger_entry.type` enum reserves `AUTH_HOLD`, `CAPTURE`, `VOID` for v2.
- Multi-currency transfers — single currency per account (per [add-account-management](../add-account-management/) D3).
- ETag concurrency on writes (lock + idempotency suffice for v1).

## Decisions

### D1. Storage model — append-only ledger + cached balance

A single `ledger_entry` table is the source of truth. Rows are never updated or deleted by application code. The cached `account.balance_minor` (from [add-account-management](../add-account-management/)) is maintained in the same DB transaction as the ledger insert, under the pessimistic lock.

**Alternatives considered.** (a) Mutable balance with no history — rejected: loses regulatory-grade audit trail. (b) Full event-sourced aggregate with projections + snapshots — rejected as over-engineered for v1.

### D2. Per-account ledger-chain `seq_no`

Assigned inside the `SELECT … FOR UPDATE` block: read `MAX(seq_no)` for the account, insert with `seq_no = max + 1`. `UNIQUE (account_id, seq_no)`.

This sequence is used **only for ledger-chain validation** (the check in [add-reconciliation](../add-reconciliation/): `balance_after[n] = balance_after[n-1] + signed[n]`) and as the anchor for cursor pagination. It is **distinct** from the per-account event sequence (`aggregate_seq_no` in [add-outbox-events](../add-outbox-events/)) that orders outbound events. Lifecycle events do not consume ledger `seq_no` values.

**Alternatives considered.** (a) `posted_at` as ordering key — rejected: clock-tie nondeterminism. (b) Global sequence — rejected: contention bottleneck. (c) Unify with event sequence — rejected: lifecycle events have no ledger row, so unification would leave gaps in the ledger chain.

### D3. Concurrency backstop — DB CHECK constraint with REVERSAL/INTEREST carve-out

`ledger_entry` rows of `type ∈ {CREDIT, DEBIT}` carry `CHECK (balance_after_minor >= -effective_overdraft_limit_minor)`. The constraint references `effective_overdraft_limit_minor`, a column on the ledger row populated at insert time from the account's current `overdraft_limit_minor` inside the locked critical section. The CHECK does **not** apply to `REVERSAL` or `INTEREST` rows: corrections (D5) and overdraft-interest accrual (introduced by [add-overdraft-interest](../add-overdraft-interest/)) may legitimately push the balance past the limit.

**Alternatives considered.** (a) CHECK referencing `account.overdraft_limit_minor` directly via subquery — rejected: Postgres CHECK constraints are row-local and IMMUTABLE; cross-table references not supported. (b) Trigger on insert that joins to `account` — rejected: triggers bypassable by replication or superuser DML; a row-local CHECK is enforced under every code path.

### D4. Money entry types

`type ∈ {CREDIT, DEBIT, REVERSAL, INTEREST}`. The `INTEREST` type is introduced here (added by [add-overdraft-interest](../add-overdraft-interest/) for the system-generated entries — the discriminator value is reserved at the ledger schema level so the migration ships once).

### D5. Reversal — counter-entry with `correlation_id`

`POST /accounts/{id}/reversal` body `{ originalEntryId, reason }`. Posts a new ledger row of `type = REVERSAL`, `signed_amount = -original.signed_amount`, `correlation_id = original.id`. `UNIQUE (correlation_id) WHERE type = 'REVERSAL'` prevents double-reversal at the DB. Reversing a `REVERSAL` is forbidden at the service layer (re-post a fresh entry instead). A reversal that would breach overdraft is **allowed** (corrections win over limits) and additionally emits `account.reversal_overdraft_breach`. The CHECK carve-out in D3 admits the breach at the DB layer.

When the original entry's account is in `CLOSED` status, the reversal MUST still succeed (corrections discovered post-close must be auditable). The account stays `CLOSED` (no transition per [add-account-management](../add-account-management/) D5). If the resulting balance is non-zero, the system emits an additional `account.closed_with_residual` event so an operator workflow can settle the residual (settlement workflow out of v1 scope — see [deferred notes §16](../../notes/account-service-deferred.md)).

If two distinct reversal requests (different `Idempotency-Key`s) target the same `originalEntryId`, the second insert fails the `UNIQUE` constraint; the JDBC adapter MUST map the violation to `409 ALREADY_REVERSED` — same code as the application-layer guard so callers see consistent semantics regardless of which layer caught the duplicate.

**Alternatives considered.** Mutate the original row — rejected (audit trail destroyed, already-published events become lies, regulatory non-compliance).

### D6. Cursor pagination for ledger endpoints

Statement / ledger-entry endpoints use opaque base64 cursors encoding the last returned `seq_no`. `GET /accounts/{id}/entries?cursor=...&limit=50` (max 200). All other list endpoints (e.g., list accounts) use Spring `Pageable` per [CODING.md § Pagination](../../../docs/conventions/CODING.md#pagination).

The cursor encodes **only** `{seq: <long>}` — filters (`type`, `from`, `to`) are not encoded; clients must repeat the filter set on every subsequent page. This is documented in the OpenAPI description.

**ADR.** New ADR (`docs/adr/0003-cursor-pagination-for-ledger-endpoints.md`) documents this carve-out before merge. Reason: page-number pagination on an append-only stream produces duplicates and skips for any client reading more than one page under write load.

**Alternatives considered.** (a) Composite `(posted_at, id)` cursor — rejected: ugly, ties under nanosecond clock collisions. (b) Stick with `Pageable` — rejected for ledger correctness.

### D7. Idempotency at the ledger layer

Partial `UNIQUE (account_id, idempotency_key) WHERE idempotency_key IS NOT NULL` on `ledger_entry` is the last-line defense against duplicate ledger rows, even if the [add-idempotency](../add-idempotency/) record-level guard is bypassed by a future bug.

### D8. Per-operation caps

Configurable `max-single-credit-minor` and `max-single-debit-minor` (defaults 1,000,000 EUR-equivalent each) — defined in [add-account-management](../add-account-management/) D7. Requests above the cap return `422 OVER_LIMIT`.

### D9. Database tuning baseline

Indexes:

- `PRIMARY KEY (account_id, seq_no)` on `ledger_entry`. The PK is **composite, account-first**, deliberately: it clusters all entries for one account together on disk (good locality for statement reads and reconciliation scans), enforces per-account `seq_no` uniqueness (D2), and avoids a separate surrogate-key index that would never be queried alone. A future DBA may be tempted to "fix" this by introducing a single-column surrogate PK and demoting `(account_id, seq_no)` to a secondary unique index — that would double the index footprint and lose the clustering benefit. Do not change without revisiting D2 + the reconciliation chain-scan plan.
- `UNIQUE (account_id, idempotency_key) WHERE idempotency_key IS NOT NULL` on `ledger_entry`.
- `UNIQUE (correlation_id) WHERE type = 'REVERSAL'` on `ledger_entry`.
- `INDEX (account_id, posted_at DESC)` on `ledger_entry` for filtered statement queries.

Additional column introduced by D3:
- `ledger_entry.effective_overdraft_limit_minor BIGINT NOT NULL` — captures the account's overdraft limit at insert time so the CHECK constraint is row-local.

### D10. Observability

- `account.credit.count`, `account.debit.count`, `account.reversal.count` (counters; tags `currency`, `outcome`).
- Account id intentionally not a metric label (high cardinality); on span attributes only.

## Risks / Trade-offs

- **Pessimistic locking on hot accounts** → throughput cap per account. *Mitigation*: short critical section, `lock_timeout` returns `RESOURCE_BUSY` rather than blocking forever; treasury/fee accounts can be split later.
- **Cached balance can drift from ledger** if a bug bypasses the locked critical section. *Mitigation*: DB CHECK constraint for CREDIT/DEBIT rows, nightly reconciliation chain + sum check (in [add-reconciliation](../add-reconciliation/)).
- **Cursor pagination diverges from `Pageable` convention.** *Mitigation*: ADR documenting the carve-out, scope limited to ledger endpoints, all other lists keep `Pageable`.
- **No two-phase debit** means the service cannot front card / POS flows. *Mitigation*: type enum reserves `AUTH_HOLD`, `CAPTURE`, `VOID`; balance response shape leaves room for `availableBalance` alongside `currentBalance`.

## Migration Plan

Greenfield. New Flyway migration creates `ledger_entry`.

## Open Questions

- **JPA vs JdbcClient**: ledger paths are SQL-heavy and benefit from explicit SQL. Default: plain `JdbcClient` for `ledger_entry`. Confirmed in the persistence-layer PR.
