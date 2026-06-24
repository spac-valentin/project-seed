## Why

After credit + debit, real money moves. When a money movement is wrong (operator error, fraud chargeback, double-charge correction), the only auditable fix is a counter-entry pointing at the original via `correlation_id`. This change adds `POST /api/v1/accounts/{id}/reversal` — the third money verb — completing the trio that future capabilities (statement, interest, reconciliation) read from. Reversal also unlocks the carve-outs in the ledger CHECK constraint (already in place from [add-credit-account](../add-credit-account/) D3) and emits two corner-case events: `account.reversal_overdraft_breach` and `account.closed_with_residual`.

## What Changes

- New endpoint `POST /api/v1/accounts/{id}/reversal` body `{originalEntryId, reason}`. Requires `Idempotency-Key` and `X-Principal`.
- Posts a new ledger row of `type=REVERSAL`, `signedAmount = -original.signedAmount`, `correlationId = original.id`.
- DB partial `UNIQUE(correlation_id) WHERE type='REVERSAL'` (already created by [add-credit-account](../add-credit-account/) D8) prevents a second reversal of the same original. The JDBC adapter MUST map the unique-constraint violation to `409 ALREADY_REVERSED` (same code as the application-layer guard for consistent semantics).
- Reversing a `REVERSAL` MUST be rejected at the application layer with `409 ALREADY_REVERSED` (re-post a fresh entry to correct a bad reversal).
- Reversal that would push `balanceAfterMinor` below `-overdraftLimitMinor` is **allowed** (corrections win over limits — the CHECK carve-out admits it) and additionally enqueues `account.reversal_overdraft_breach`.
- Reversal on `CLOSED` is allowed (corrections discovered post-close must be auditable). The account stays `CLOSED`; if the resulting balance is non-zero, the system additionally enqueues `account.closed_with_residual` for the operator-workflow consumer.
- Three new event types: `account.reversed`, `account.reversal_overdraft_breach`, `account.closed_with_residual`.

## Capabilities

### Modified Capabilities

- `ledger`: adds Reversal operation requirement.
- `outbox-events`: extends catalog with `account.reversed`, `account.reversal_overdraft_breach`, `account.closed_with_residual`.

## Impact

- **Depends on** [add-credit-account](../add-credit-account/) (ledger schema, CHECK carve-out, `correlation_id` index), [add-debit-account](../add-debit-account/) (DEBIT rows to reverse).
- **No new Flyway migration** — the schema already supports `type=REVERSAL` and the `correlation_id` column + partial UNIQUE index.
- **No new libs**.
- **No Helm chart changes**.
- **New feature package**: `reverseentry/`.
- **New error type**: `AlreadyReversedException`.
- **New Micrometer metric**: `account.reversal.count` (counter, tag `outcome`).
- **New runbook section**: how to handle `account.closed_with_residual` and `account.reversal_overdraft_breach` alerts (operator workflows deferred — see [notes/account-service-deferred.md §16](../../notes/account-service-deferred.md)).
