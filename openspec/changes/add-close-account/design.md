## Context

Small endpoint, big invariant. Close is the terminal transition; once `CLOSED`, the account stays `CLOSED` (reopen is explicitly out — statement continuity, idempotency-key collision risk, downstream state-machine pain). The balance-zero invariant is checked here even though it can't yet be violated.

## Goals / Non-Goals

**Goals**
- A clean terminal transition with a structured rejection when the balance is non-zero.
- Future-proofing for the post-close reversal case ([add-reverse-entry](../add-reverse-entry/)): the spec already names the carve-out (reversal may leave a non-zero balance on a CLOSED account; we'll emit `account.closed_with_residual` then) so consumers can subscribe early.

**Non-Goals**
- Reopen (deferred forever — see [notes/account-service-deferred.md §11](../../notes/account-service-deferred.md)).
- Dormancy / escheatment (deferred — §3).
- Customer-initiated close (v1 just exposes the endpoint; permission model is delegated to the gateway).

## Decisions

### D1. Pre-conditions: `OPEN` or `FROZEN`, balance == 0

Close is allowed from `OPEN` or `FROZEN`; rejected from `CLOSED` (terminal) with `409 INVALID_STATE_TRANSITION`. Close requires `balance_minor == 0`; otherwise `409 NON_ZERO_BALANCE_ON_CLOSE`.

Until [add-credit-account](../add-credit-account/) lands, `balance_minor` is always 0 by construction (no way to credit), so the NON_ZERO_BALANCE_ON_CLOSE branch is unreachable in production but tested via seeded-balance fixtures in integration tests.

### D2. `closed_at`

Set to `Instant.now()` on success. The column already exists in `account` from [add-list-accounts](../add-list-accounts/) D1.

### D3. Event

`account.closed` payload: `accountId`, `closedAt`, `actorId`, `previousStatus` (`OPEN | FROZEN`). The `previousStatus` is included so consumers can distinguish "closed from active" vs "closed from frozen" without joining the account-history they don't have.

### D4. CLOSED is terminal — no reopen

Documented invariant. Unfreeze on `CLOSED` is rejected with `409 INVALID_STATE_TRANSITION` (already covered by [add-freeze-unfreeze](../add-freeze-unfreeze/)'s state check, which now needs to handle CLOSED explicitly). Re-opening = open a fresh account with a new id.

### D5. Post-close reversal handling — forward reference

[add-reverse-entry](../add-reverse-entry/) will introduce reversals that target ledger entries on accounts now in `CLOSED`. A post-close reversal MAY leave a non-zero balance; the account stays `CLOSED`; an additional `account.closed_with_residual` event is emitted. That capability extends this change's invariants in a documented, additive way; no rework here.

## Risks / Trade-offs

- **NON_ZERO_BALANCE_ON_CLOSE check is unreachable today** — tests use seeded data. *Mitigation*: the test exists, so when [add-credit-account](../add-credit-account/) lands, the check is already wired and proven.

## Migration Plan

No schema changes.
