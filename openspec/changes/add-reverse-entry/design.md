## Context

Reversal is the "corrections win" verb. Two corner cases drive the design: (a) reversal may breach overdraft because correcting an erroneous credit can legitimately push the customer past their limit; (b) reversal may target an entry on a `CLOSED` account because errors are sometimes discovered post-close. Both cases emit additional warning events so consumers (ops, accounting, customer-service) can act.

## Goals / Non-Goals

**Goals**
- Immutable counter-entry semantics (never mutate the original).
- Double-reversal protection at the DB layer (the partial UNIQUE on `correlation_id`).
- Consistent `ALREADY_REVERSED` mapping whether the app guard or the DB constraint fires.
- Two explicit warning events for the corner cases — consumers know without reading the ledger.

**Non-Goals**
- Auto-settlement of `closed_with_residual` (the operator workflow is deferred — see [notes/account-service-deferred.md §16](../../notes/account-service-deferred.md)).
- Partial reversals (the whole entry reverses; partial is a fresh entry).
- Cross-account compensation (a reversal affects exactly one account: the original entry's account).

## Decisions

### D1. Counter-entry with `correlation_id`

`POST /accounts/{id}/reversal` body `{originalEntryId, reason}`. Inserts a new row of `type = REVERSAL`, `signed_amount = -original.signed_amount`, `correlation_id = original.id`. The `correlation_id` is the only field that ties the two rows together; the original is never touched.

**Alternatives considered.** Mutate the original row — rejected: audit trail destroyed, already-published events become lies, regulatory non-compliance.

### D2. Double-reversal protection via DB UNIQUE

Partial `UNIQUE (correlation_id) WHERE type = 'REVERSAL'` (the index is already created by [add-credit-account](../add-credit-account/) D8) ensures one original can have at most one reversal. The JDBC adapter MUST catch the violation and map it to `409 ALREADY_REVERSED`. This is the same code the application-layer guard uses when it detects `original.type == REVERSAL`, so callers see consistent semantics whether the duplicate-reversal is caught early (app guard) or late (DB).

### D3. Reversing a REVERSAL is forbidden at the app layer

If the operator made a bad reversal, the corrective move is to post a fresh CREDIT or DEBIT for the same magnitude — not a reversal of the reversal. Reversing a `REVERSAL` returns `409 ALREADY_REVERSED`.

### D4. Reversal breach is allowed — corrections win

If `signed_amount_minor = -original.signed_amount` would push `balance_after_minor` below `-overdraft_limit_minor`, the row is still inserted (the CHECK constraint from [add-credit-account](../add-credit-account/) D3 carves out REVERSAL). The system additionally enqueues an `account.reversal_overdraft_breach` event so an alerting consumer can investigate the underlying error.

**Why.** Banking: a reversal undoes a known error. Refusing it because it breaches the limit traps the customer in a wrong-balance state.

### D5. Reversal on CLOSED is allowed

A correction discovered post-close must be auditable. The reversal succeeds; the account stays `CLOSED` (no transition, no reopen — per [add-close-account](../add-close-account/) D4); if the resulting balance is non-zero, the system additionally enqueues `account.closed_with_residual`.

The closed-with-residual settlement workflow (refund / write-off / escheatment / recovery case) is **out of v1 scope** — see [notes/account-service-deferred.md §16](../../notes/account-service-deferred.md). The event provides the alerting hook.

### D6. Event payloads

- `account.reversed`: `accountId`, `entryId` (the reversal row id), `originalEntryId`, `signedAmountMinor` (the reversal's signed amount, opposite of original), `balanceAfterMinor`, `actorId`, `postedAt`, `reason`.
- `account.reversal_overdraft_breach`: `accountId`, `entryId`, `originalEntryId`, `balanceAfterMinor`, `overdraftLimitMinor`, `actorId`, `postedAt`. (Warning event; consumers alert.)
- `account.closed_with_residual`: `accountId`, `triggerEntryId` (the reversal that caused the residual), `residualBalanceMinor`, `currency`, `actorId`, `triggeredAt`. (Operator-workflow event.)

When a single reversal triggers multiple events (e.g. on a closed account, with overdraft breach AND residual), the events get distinct `aggregateSeqNo` values in this order: `account.reversed`, `account.reversal_overdraft_breach`, `account.closed_with_residual`.

## Risks / Trade-offs

- **Reversal can produce an arbitrary balance** including very-negative values on accounts that already had non-zero balance. *Mitigation*: warning event surfaces the breach; the reconciliation job ([add-reconciliation](../add-reconciliation/)) is unaffected (sum still matches).

## Migration Plan

No schema changes.
