## Why

After [add-credit-account](../add-credit-account/), customers can deposit but not withdraw. This change adds `POST /api/v1/accounts/{id}/debit` — the symmetric verb. Together with credit + the overdraft model, accounts can now hold and move money under bounded rules.

## What Changes

- New endpoint `POST /api/v1/accounts/{id}/debit` with the same request/response shape as credit: body `{amount: Money, reason?: string}`. Requires `Idempotency-Key` and `X-Principal`.
- Allowed on `OPEN`. Rejected on `FROZEN` with `409 ACCOUNT_FROZEN` (the "freeze blocks debits" semantic from [add-freeze-unfreeze](../add-freeze-unfreeze/) D2 finally activates). Rejected on `CLOSED` with `409 ACCOUNT_CLOSED`.
- Computes prospective `balanceAfterMinor = balance - amount`. If `< -overdraftLimitMinor` → `409 INSUFFICIENT_FUNDS` (CHECK constraint as backstop).
- Per-op cap `account-service.limits.max-single-debit-minor` (default `100_000_000`).
- Inserts a `DEBIT` ledger row with `signedAmountMinor = -amount`, updates cached balance, emits `account.debited`.
- New event type `account.debited`.

## Capabilities

### Modified Capabilities

- `ledger`: adds Debit operation requirement.
- `outbox-events`: extends catalog with `account.debited`.

## Impact

- **Depends on** [add-credit-account](../add-credit-account/) (ledger table, type enum, lock, persistence port).
- **No new Flyway migration** — the ledger table already supports `type=DEBIT`.
- **No new libs**.
- **No Helm chart changes**.
- **New feature package**: `debitaccount/`.
- **New error type**: `InsufficientFundsException`, `AccountFrozenException`.
- **New Micrometer metric**: `account.debit.count` (counter, tags `currency`, `outcome`).
