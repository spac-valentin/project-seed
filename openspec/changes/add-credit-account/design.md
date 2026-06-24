## Context

This change introduces the ledger — the source of truth for every monetary state change in the service. Credit is the first verb that writes to it; debit ([add-debit-account](../add-debit-account/)) and reversal ([add-reverse-entry](../add-reverse-entry/)) follow with thin slices on top of the foundation laid here. Interest ([add-overdraft-interest](../add-overdraft-interest/)) uses the `INTEREST` type that's already in the enum.

Credit itself is mechanically simple: lock account, validate, compute `seqNo`, insert ledger row, update cached balance, emit event, commit. The heavyweight bits are the ledger schema, the carve-out CHECK, the typing, and the open-extension.

## Goals / Non-Goals

**Goals**
- Append-only audit trail by construction; no row is ever updated.
- Per-account total ordering via `seq_no` (the ledger-chain sequence).
- Cached balance maintained in the same TX as the ledger insert.
- DB-level non-negative-balance backstop for CREDIT/DEBIT with carve-out for REVERSAL/INTEREST.
- Ledger-level UNIQUE backstop against duplicate inserts.
- Open-with-deposit lands here end-to-end.

**Non-Goals**
- Two-phase debit (`AUTH_HOLD`, `CAPTURE`, `VOID`) — deferred but the type enum is left extensible.
- Cross-currency transfers — single currency per account.
- Multi-leg postings (transfer to another account) — deferred.

## Decisions

### D1. Append-only ledger + cached balance

A single `ledger_entry` table is the source of truth. Rows are never updated or deleted by application code. The cached `account.balance_minor` is maintained in the same DB transaction as the ledger insert, under the pessimistic lock established in [add-open-account](../add-open-account/) D5.

**Alternatives considered.** (a) Mutable balance with no history — rejected: loses regulatory-grade audit trail. (b) Full event-sourced aggregate with projections — rejected as over-engineered for v1.

### D2. Per-account ledger-chain `seq_no`

Assigned inside the `SELECT … FOR UPDATE` block: read `MAX(seq_no)` for the account, insert with `seq_no = max + 1`. `UNIQUE (account_id, seq_no)`.

This sequence is **only for ledger-chain validation** (used by [add-reconciliation](../add-reconciliation/)) and as the anchor for cursor pagination ([add-list-entries](../add-list-entries/)). It is distinct from the per-account event sequence (`aggregate_seq_no` in `outbox-events`, established by [add-open-account](../add-open-account/) D6); lifecycle events do not consume ledger `seq_no` values.

### D3. CHECK with REVERSAL/INTEREST carve-out

`CHECK (type IN ('REVERSAL', 'INTEREST') OR balance_after_minor >= -effective_overdraft_limit_minor)`.

- CREDIT/DEBIT rows: must stay within `-overdraft_limit`. This is the day-to-day invariant.
- REVERSAL rows: bypass. Corrections discovered post-fact may push balance past the limit (used by [add-reverse-entry](../add-reverse-entry/)).
- INTEREST rows: bypass. Overdraft interest accrues even when already past the limit (used by [add-overdraft-interest](../add-overdraft-interest/)).

`effective_overdraft_limit_minor` is captured at insert time from the account's current `overdraft_limit_minor` inside the locked critical section. This makes the constraint row-local (Postgres CHECK constraints cannot reference other tables).

**Alternatives considered.** (a) CHECK referencing `account.overdraft_limit_minor` via subquery — rejected: Postgres CHECK constraints are row-local and IMMUTABLE; cross-table refs not supported. (b) Trigger on insert — rejected: triggers can be bypassed by replication / superuser DML.

### D4. Type enum reserved up-front

`type ∈ {CREDIT, DEBIT, REVERSAL, INTEREST}` is declared in this migration even though [add-debit-account](../add-debit-account/), [add-reverse-entry](../add-reverse-entry/), and [add-overdraft-interest](../add-overdraft-interest/) introduce the verbs that use the other values. Reserving the enum prevents a 4-migration parade rewriting the same column.

### D5. Idempotency at the ledger layer

Partial `UNIQUE (account_id, idempotency_key) WHERE idempotency_key IS NOT NULL` on `ledger_entry`. Last-line defense against duplicate ledger rows — even if the [add-open-account](../add-open-account/) record-level guard is bypassed by a future bug (e.g., a system actor inserts directly).

### D6. Open with `openingDeposit` lands here

[add-open-account](../add-open-account/) D12 stub-rejected `openingDeposit`. This change lifts the stub by:
- Inserting a `CREDIT` ledger row with `seqNo=1` in the same TX as the account insert.
- Carrying the open request's `Idempotency-Key` on the CREDIT row's `idempotency_key` column.
- Emitting BOTH `account.opened` (`aggregateSeqNo=1`) AND `account.credited` (`aggregateSeqNo=2`).

Consumers that already subscribe to `account.credited` will see opening deposits without special-casing, which is exactly the goal of the "emit both events" decision.

### D7. Per-op cap

`account-service.limits.max-single-credit-minor` (default `100_000_000`). Requests above the cap return `422 OVER_LIMIT`. Fat-finger / trivial-abuse guard; not velocity-based, not per-account, not per-customer. A real anti-fraud service is deferred.

### D8. Database tuning baseline

- `PRIMARY KEY (account_id, seq_no)` on `ledger_entry`. Composite, account-first, deliberately. Clusters entries by account on disk (good locality for statement reads and reconciliation scans), enforces per-account `seq_no` uniqueness, avoids a separate surrogate-key index that would never be queried alone. A future DBA may be tempted to "fix" this by introducing a single-column surrogate PK; do not change without revisiting D2 + reconciliation chain-scan plan.
- `UNIQUE (account_id, idempotency_key) WHERE idempotency_key IS NOT NULL` (D5).
- `UNIQUE (correlation_id) WHERE type = 'REVERSAL'` (reserved for [add-reverse-entry](../add-reverse-entry/)).
- `INDEX (account_id, posted_at DESC)` for filtered statement queries by [add-list-entries](../add-list-entries/).

### D9. JdbcClient vs JPA

Ledger paths are SQL-heavy and benefit from explicit SQL. Default: `JdbcClient` for the ledger adapter (raw SQL inserts, batch reads); JPA stays for `account` (already established by [add-list-accounts](../add-list-accounts/)).

### D10. Observability

`account.credit.count` (counter, tags `currency`, `outcome`). `outcome ∈ {success, currency_mismatch, invalid_amount, over_limit, account_closed, …}`. Account id deliberately not a metric label (high cardinality).

## Risks / Trade-offs

- **Schema for verbs that don't exist yet** (DEBIT, REVERSAL, INTEREST) ships now. *Mitigation*: explicit; saves migration churn over the next 4 changes.
- **CHECK constraint without subquery support** forced the row-local-column approach. *Mitigation*: `effective_overdraft_limit_minor` is captured at insert; future PATCH-down-the-limit can't violate already-valid history.

## Migration Plan

`V004__ledger_entry.sql` creates the table and all indexes/constraints listed in D8.

## Open Questions

- **Per-op cap value**: 100_000_000 minor units = 1M EUR or USD. Confirm with product before deploy. Bumpable via config; not part of the schema.
