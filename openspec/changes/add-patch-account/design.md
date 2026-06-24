## Context

Small surface, opinionated semantics. Two patchable fields, strict rejection of anything else. Status transitions explicitly go through dedicated `/freeze`, `/unfreeze`, `/close` endpoints — never PATCH — to keep audit trails separate per intent.

## Goals / Non-Goals

**Goals**
- Tightly scoped PATCH that resists scope creep.
- RFC 7396 wire shape with strict-unknown rejection.
- Per-field event emission (no spurious events on no-op patches).
- Idempotency-correct: no-op PATCH still records the idempotency tuple.

**Non-Goals**
- ETag / If-Match concurrency on PATCH — deferred ([notes/account-service-deferred.md §13](../../notes/account-service-deferred.md)).
- Patching `customerId` or `currency` — immutable invariants.
- Patching `status` — use dedicated endpoints.

## Decisions

### D1. Patchable fields — `overdraftLimitMinor`, `displayName` only

Per project-wide PATCH convention: status transitions never go through PATCH; tunable fields do. The two chosen are the only fields with operational legitimacy to change post-open:
- `overdraftLimitMinor`: ops adjusts overdraft tolerance.
- `displayName`: customer renames their "Vacation savings" account.

### D2. Strict-unknown rejection — `UNSUPPORTED_PATCH_FIELDS`

RFC 7396's "ignore unknown" is intentionally overridden. Any JSON key not in the patchable set returns `422 UNSUPPORTED_PATCH_FIELDS`. This includes `customerId`, `currency`, `status`, `balance_minor`, `next_event_seq`, and arbitrary garbage like `{"foo":"bar"}`.

**Why.** Banking surface conservatism. A misnamed key from a client should be loud, not silently ignored.

### D3. `null` vs missing — "no change"

`null` on a patchable field MUST mean "no change". An empty string (`""`) on `displayName` MUST be rejected as `INVALID_DISPLAY_NAME` — empty display names are not useful and likely a bug. A PATCH whose every field is `null` is a no-op (see D6).

### D4. Lower overdraft below currently-used overdraft

Rejected as `422 OVERDRAFT_LOWER_THAN_USED`. The "currently used overdraft" is `|min(0, balanceMinor)|`. Until [add-debit-account](../add-debit-account/) lights up negative balances, this check is vacuous — but it's wired and tested here so it's never accidentally skipped later.

### D5. State preconditions — `OPEN` or `FROZEN`

PATCH on `CLOSED` returns `409 ACCOUNT_CLOSED`. There's no operational reason to retune a closed account.

### D6. No-op PATCH semantics

A PATCH where every supplied field's value equals the current value (or is `null`):
- MUST create the idempotency record so a network retry returns the same cached response.
- MUST NOT emit any outbox event — there's no state change to broadcast.
- MUST return `200 OK` with the unchanged resource.

**Alternatives considered.** (a) Treat no-op PATCH as a pure read (skip idempotency) — rejected: breaks the "every mutation is idempotent-tracked" contract. (b) Emit a `account.patched_no_op` event for audit — rejected: heavy on outbox, the idempotency record already preserves intent.

### D7. Per-field event emission

Only emit `account.overdraft_limit_changed` if the limit actually changed; only emit `account.display_name_changed` if the name actually changed. Both can fire in the same PATCH if both fields change. Consumers see one event per actual change, not one per request.

Payloads:
- `account.overdraft_limit_changed`: `accountId`, `previousLimit`, `newLimit`, `actorId`, `changedAt`.
- `account.display_name_changed`: `accountId`, `previousName` (nullable), `newName` (nullable when explicitly cleared in a future change — not in v1, but the field is nullable for forward-compat), `actorId`, `changedAt`.

## Risks / Trade-offs

- **Strict-unknown rejection** breaks clients that send extra debug fields. *Mitigation*: documented in OpenAPI; clients should send a clean merge-patch payload.

## Migration Plan

No schema changes.
