---
title: "Banking Ledger Design (account-service)"
type: "concept"
status: "active"
source_paths:
  - "openspec/changes/_superseded/add-account-service/design.md"
  - "openspec/changes/_superseded/add-account-service/proposal.md"
  - "openspec/notes/account-service-deferred.md"
updated_at: "2026-06-26"
---

# Banking Ledger Design

This is the domain design for `account-service`, the first planned service in the repo (see
[[account-service-plan]] for the implementation sequencing — **no code exists yet**; this page captures the
design rationale from the original, now-superseded big-bang proposal at
[openspec/changes/_superseded/add-account-service/](../../openspec/changes/_superseded/add-account-service/),
which is kept around purely for diffing against the split changes).

## Core model

- **Append-only ledger** (`ledger_entry`) is the source of truth for every monetary state change; `account`
  carries a cached `balance_minor` maintained in the same transaction. Rejected alternatives: mutable
  balance-only (loses audit trail), full event-sourcing with snapshots (over-engineered for v1).
- **Concurrency**: every mutating op opens its DB transaction with `SELECT ... FOR UPDATE` on the account row,
  bumps `account.next_event_seq`, assigns the ledger `seq_no`, writes ledger + outbox rows, updates cached
  balance, commits. `lock_timeout=5s`, `statement_timeout=10s` bound runaway holds. Optimistic locking and
  Serializable isolation were both rejected (retry noise / unpredictable serialization failures).
- **Two independent sequence counters per account**, easy to conflate:
  - `seq_no` (ledger chain) — assigned via `MAX(seq_no)+1` inside the lock; drives ledger-chain validation
    (reconciliation), cursor pagination on the entries endpoint. `PRIMARY KEY (account_id, seq_no)` — composite,
    account-first, deliberately, for disk locality and to avoid a second index. Do not "fix" this into a
    surrogate PK without revisiting the reconciliation chain-scan plan.
  - `aggregate_seq_no` (event order) — assigned via `account.next_event_seq`; drives Pub/Sub ordering
    (`(aggregate_id, aggregate_seq_no)` UNIQUE on `outbox`, used as the Pub/Sub ordering key). Covers *both*
    ledger events and lifecycle events (freeze, PATCH, etc. don't write ledger rows, so unifying the two counters
    would leave gaps in the ledger chain).
- **DB CHECK backstop**: `ledger_entry` rows of type `CREDIT`/`DEBIT` carry
  `CHECK (balance_after_minor >= -effective_overdraft_limit_minor)`, where `effective_overdraft_limit_minor` is
  copied onto the row at insert time (Postgres CHECK constraints can't reference another table). The check does
  **not** apply to `REVERSAL` or `INTEREST` rows — both are allowed to push balance past the limit by design (see
  below).

## Money & currency

- `record Money(long minorUnits, Currency currency)` — integer math, no `BigDecimal` in the domain.
- Single currency per account, immutable, set at open, validated via `java.util.Currency.getInstance(code)`.
- Wire format `{"amount":"100.00","currency":"EUR"}`; decimal scale must equal
  `currency.getDefaultFractionDigits()` or the request is `INVALID_AMOUNT`.

## Idempotency

- `Idempotency-Key` header required on **every** mutating endpoint (not just credit/debit — open/close/freeze/
  PATCH races would otherwise double-create or desync the audit trail).
- Scope `(principal, idempotency_key)`, 24h TTL, states `IN_FLIGHT`/`COMPLETED`. Same key+hash+`COMPLETED` →
  replay cached response; same key+hash+`IN_FLIGHT` → `409`; same key, different hash → `422`.
- Ledger-level backstop: `UNIQUE(account_id, idempotency_key)` on `ledger_entry`.

## Lifecycle

`OPEN ⇄ FROZEN`, `OPEN → CLOSED`, `FROZEN → CLOSED` (terminal, no reopen — statement continuity and idempotency
collision risk). `FROZEN` permits credits, blocks debits (`ACCOUNT_FROZEN`). Close requires `balance_minor==0`
(`NON_ZERO_BALANCE_ON_CLOSE` otherwise).

**Post-close reversal is the one exception**: a reversal correcting an error discovered after close MUST still
succeed even though the account stays `CLOSED`; if it leaves a non-zero balance, an `account.closed_with_residual`
event fires so a (not-yet-built) operator workflow can settle it. See [[account-service-deferred]] §16.

## Reversal

`POST .../reversal` posts a counter-entry: `type=REVERSAL`, `signedAmount=-original.signedAmount`,
`correlationId=original.id`. `UNIQUE(correlation_id) WHERE type='REVERSAL'` blocks double-reversal; reversing a
`REVERSAL` is rejected at the service layer (`ALREADY_REVERSED` — re-post a fresh entry instead). A reversal that
breaches the overdraft limit is **allowed** (corrections win over limits) and emits a warning event
`account.reversal_overdraft_breach`.

## Overdraft interest

Flat 10% APR behind an `OverdraftInterestStrategy` port (`calculateInterest(accountId, Stream<LedgerEntry>,
periodStart, periodEnd): Money`) so the rate model can change without touching the scheduler. The stream
parameter is deliberate — long account histories shouldn't be materialized into memory on every monthly run.
Act/365 daily accrual (replay end-of-day balance for each day; accrue `|balance| * rate / 365` if negative),
posted monthly via `@Scheduled(cron="0 5 0 1 * *", zone="UTC")`, idempotency key
`interest:<accountId>:<YYYY-MM>`. `FROZEN` accounts still accrue and get charged; `CLOSED` accounts are excluded.

## Outbox + Pub/Sub

`outbox` table written in the same transaction as the state change; `@Scheduled` poller every 200ms, batches of
100 via `SELECT ... FOR UPDATE SKIP LOCKED`. Envelope: `{eventId, eventType, schemaVersion, aggregateId,
aggregateSeqNo, occurredAt, data}`. Consumers dedupe on `eventId`, order on `(aggregateId, aggregateSeqNo)`.
Pub/Sub ordering key = `aggregate_id`. Retention 7 days post-publish. Rejected alternative: Debezium/CDC (breaks
"service owns its events"; direct publish-without-outbox isn't transactionally consistent).

## Reconciliation

Nightly read-only job (originally 02:00 UTC). Per account: sum-check (`SUM(signed_amount_minor) ==
balance_minor`) and chain-check (`balance_after[n] == balance_after[n-1] + signed_amount[n]` in `seq_no` order).
Drift is **never auto-corrected** — it always means a bug, unauthorized write, or storage corruption, all of
which need a human. The actual implementation change (`add-reconciliation`) runs each account's check in its own
`REPEATABLE READ READ ONLY` transaction rather than one long transaction across all accounts.

## Pagination carve-out

Ledger/statement endpoints use opaque base64 cursors keyed on `seq_no` instead of the project-wide `Pageable`
convention (see [[coding-conventions]] / [.claude/rules/controllers.md](../../.claude/rules/controllers.md)) —
page-number pagination on a growing append-only stream produces duplicates/skips. All other list endpoints (e.g.
list-accounts) keep `Pageable`. This divergence is meant to be documented in its own ADR before merge (not yet
written, per [[account-service-deferred]] §1).

## Trust boundary

The service does not authenticate; it trusts an upstream `X-Principal: <id>` header for actor identity and
idempotency scope (`Non-Goal` in this version — see [[account-service-deferred]] §17 for the v2 hardening plan:
mTLS, shared-secret header, NetworkPolicy). `CustomerPort` is a stub that always validates `true` in v1
([[account-service-deferred]] §10).

For what is explicitly out of scope and why, see [[account-service-deferred]]. For the actual change-by-change
build order, see [[account-service-plan]].
