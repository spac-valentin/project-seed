## Context

Small change: two paired endpoints toggling `OPEN ⇄ FROZEN`. All infrastructure (lock, idempotency, outbox, X-Principal) is already in place from [add-open-account](../add-open-account/).

## Goals / Non-Goals

**Goals**
- Idempotent freeze + unfreeze with structured `reason`.
- Clear `INVALID_STATE_TRANSITION` semantics.
- Event emission via the existing outbox contract.

**Non-Goals**
- The "FROZEN blocks debits, allows credits" semantic — lands when debit/credit do, in [add-debit-account](../add-debit-account/) and [add-credit-account](../add-credit-account/).
- Per-status TTLs / auto-unfreeze — deferred.

## Decisions

### D1. Paired endpoints

Two endpoints, two services, but conceptually the same toggle. Pair them in one change to avoid two near-identical PRs and to keep their tests side-by-side.

### D2. `reason` is required and enumerated

`{SUSPECTED_FRAUD, COURT_ORDER, KYC_INCOMPLETE, OPERATIONAL, OTHER}`. Stored on the outbox event payload (not on the `account` row — keeping the row minimal; the audit trail lives in events). Invalid value → `422` via Jackson deserialization mapped by `GlobalExceptionHandler`.

**Alternatives considered.** (a) Free-text `reason` — rejected: bad for analytics, easier to mis-spell. (b) Drop `reason` — rejected: regulators want it; cheap to add.

### D3. Transition rules

- Freeze: `OPEN → FROZEN` (success); `FROZEN → FROZEN` (idempotent — same `Idempotency-Key` returns cached `200`; different key on already-FROZEN account → 409 `INVALID_STATE_TRANSITION`); `CLOSED` (terminal) → 409 `INVALID_STATE_TRANSITION`.
- Unfreeze: `FROZEN → OPEN` (success); `OPEN` → 409 `INVALID_STATE_TRANSITION`; `CLOSED` → 409 `INVALID_STATE_TRANSITION`.

### D4. Event emission

`account.frozen` payload: `accountId`, `reason`, `actorId`, `frozenAt`. `account.unfrozen` payload: `accountId`, `reason`, `actorId`, `unfrozenAt`. Both events get an `aggregateSeqNo` from the per-account counter, monotonically increasing relative to any prior events on the account (e.g. `account.opened` = 1, then `account.frozen` = 2).

## Risks / Trade-offs

- **Different-key freeze on already-frozen account is a 409 surprise** for clients that don't track state. *Mitigation*: documented in OpenAPI; same-key replay handles the safe retry path.

## Migration Plan

No schema changes.
