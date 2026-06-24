## Context

Symmetric to credit, but with three additional preconditions: `FROZEN` rejects, `CLOSED` rejects, and `balance - amount` must not breach the overdraft limit.

## Goals / Non-Goals

**Goals**
- Symmetric API shape to credit so client libraries can share serialization.
- Strict overdraft check at both the app layer (for clean error code) and the DB layer (CHECK as backstop).
- Activate the `FROZEN`-blocks-debits semantic that was reserved by [add-freeze-unfreeze](../add-freeze-unfreeze/).

**Non-Goals**
- Two-phase debit (`AUTH_HOLD`, `CAPTURE`, `VOID`) — deferred (the `type` enum already reserves placeholders for future use in [add-credit-account](../add-credit-account/) D4).
- Per-account velocity caps — deferred.

## Decisions

### D1. Overdraft check is application-layer first, DB CHECK second

The application MUST compute `prospectiveBalance = balance - amount` and reject with `409 INSUFFICIENT_FUNDS` before attempting the insert. The DB `CHECK` constraint (established by [add-credit-account](../add-credit-account/) D3) is a backstop that fires only if the application check is bypassed by a future bug — in that case the DB `CheckConstraintViolationException` is mapped to the same `409 INSUFFICIENT_FUNDS` so callers see consistent semantics.

### D2. FROZEN blocks debits, CLOSED blocks everything

- `FROZEN`: debit rejected with `409 ACCOUNT_FROZEN`. Credits still allowed (per [add-credit-account](../add-credit-account/)).
- `CLOSED`: debit rejected with `409 ACCOUNT_CLOSED`. Same as credit on closed.

### D3. Per-op cap

`account-service.limits.max-single-debit-minor` (default `100_000_000`). Same shape as the credit cap from [add-credit-account](../add-credit-account/) D7. Mirror the cap rather than share one config — they may diverge over time (debit caps are typically tighter for fraud reasons).

### D4. Event

`account.debited` payload mirrors `account.credited`: `accountId`, `entryId`, `seqNo` (ledger-chain), `amount` (positive `Money` — the magnitude), `balanceAfterMinor`, `actorId`, `postedAt`, `reason?`. Convention: payload `amount` is non-negative (the debited amount); the ledger row's `signedAmountMinor` carries the sign. This way consumers don't have to flip signs to render UI.

## Risks / Trade-offs

- **Two concurrent debits of the full balance**: the pessimistic lock serializes them, so exactly one succeeds with `INSUFFICIENT_FUNDS` on the loser. If the lock times out (rare), one client gets `503 RESOURCE_BUSY`.

## Migration Plan

No schema changes.
