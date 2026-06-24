## Why

After [add-freeze-unfreeze](../add-freeze-unfreeze/), accounts can be opened, listed, retrieved, and toggled between `OPEN` and `FROZEN`, but they can never reach the end-of-life state. This change adds `POST /api/v1/accounts/{id}/close` — the terminal lifecycle transition. After this change, an operator (or eventually the customer) can close an account, and downstream consumers can subscribe to `account.closed`.

## What Changes

- New endpoint `POST /api/v1/accounts/{id}/close` requiring `Idempotency-Key` and `X-Principal`.
- Transitions `OPEN → CLOSED` or `FROZEN → CLOSED`. `CLOSED` is terminal — no further status transitions allowed (no reopen).
- Close requires `balance_minor == 0`; otherwise `409 NON_ZERO_BALANCE_ON_CLOSE`. This invariant is vacuously true until [add-credit-account](../add-credit-account/) lights up the ledger, but the check is implemented and tested here so the rule is enforced from day one.
- Sets `closed_at = Instant.now()` on success.
- New event type `account.closed` plugs into the outbox catalog from [add-open-account](../add-open-account/) and [add-freeze-unfreeze](../add-freeze-unfreeze/).

## Capabilities

### Modified Capabilities

- `account-management`: adds Close requirement; extends Lifecycle-transitions with `OPEN → CLOSED`, `FROZEN → CLOSED`, and `CLOSED` is terminal.
- `outbox-events`: extends event-types catalog with `account.closed`.

## Impact

- **Depends on** [add-freeze-unfreeze](../add-freeze-unfreeze/) (`FROZEN` state must exist to transition out of), [add-open-account](../add-open-account/) (idempotency, lock, outbox, X-Principal).
- **No DB migration** — `closed_at` and `status` already exist in `account` from [add-list-accounts](../add-list-accounts/) D1.
- **No libs additions**.
- **No Helm chart changes**.
- **New feature package**: `closeaccount/`.
