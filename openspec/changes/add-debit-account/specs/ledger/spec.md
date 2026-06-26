## ADDED Requirements

### Requirement: Debit operation

The system SHALL expose `POST /api/v1/accounts/{id}/debit` accepting `{amount: Money, reason?: string}`. The endpoint requires `Idempotency-Key` and `X-Principal`. On success it MUST insert a `DEBIT` ledger row with `signedAmountMinor = -amount`, update the cached balance, and enqueue an `account.debited` event in the outbox — all in one transaction.

Debit MUST succeed only when `balanceAfterMinor >= -overdraftLimitMinor`; otherwise the system MUST return `409 Conflict` with `type=https://api.project-seed.dev/problems/insufficient-funds` and write no rows. Debit MUST be rejected on `FROZEN` accounts with `type=https://api.project-seed.dev/problems/account-frozen` and on `CLOSED` accounts with `type=https://api.project-seed.dev/problems/account-closed`. `amount` MUST be strictly positive (non-positive → `422 INVALID_AMOUNT`); `amount.currency` MUST equal the account's currency (mismatch → `422 CURRENCY_MISMATCH`); `amount.amount` MUST have decimal scale equal to `currency.getDefaultFractionDigits()` (mismatch → `422 INVALID_AMOUNT`); `amount.minorUnits` MUST NOT exceed `account-service.limits.max-single-debit-minor` (over → `422 OVER_LIMIT`).

The DB-level `CHECK (type IN ('REVERSAL', 'INTEREST') OR balance_after_minor >= -effective_overdraft_limit_minor)` constraint (from `add-credit-account`) acts as a backstop: if the application-layer check is somehow bypassed, the constraint fires and the resulting `CheckConstraintViolationException` MUST be mapped to `409 INSUFFICIENT_FUNDS`.

#### Scenario: Debit within balance

- **WHEN** the client debits `50.00 EUR` from an account with balance `100.00 EUR`
- **THEN** the new balance is `50.00 EUR`, the ledger has a `DEBIT` row with `signedAmountMinor=-5000` and `balanceAfterMinor=5000`, and `account.debited` is enqueued

#### Scenario: Debit using overdraft

- **WHEN** the client debits `150.00 EUR` from an account with balance `100.00 EUR` and `overdraftLimitMinor=10000` (allows down to -100.00)
- **THEN** the debit succeeds; new `balanceMinor = -5000`

#### Scenario: Debit exceeding overdraft

- **WHEN** the client debits `200.00 EUR` from an account with balance `0` and `overdraftLimitMinor=10000`
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/insufficient-funds` and writes no rows

#### Scenario: Debit on frozen account

- **WHEN** the client debits a `FROZEN` account
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/account-frozen`

#### Scenario: Debit on closed account

- **WHEN** the client debits a `CLOSED` account
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/account-closed`

#### Scenario: Debit over cap

- **WHEN** the configured `max-single-debit-minor=100000000` and the client debits `200000000`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/over-limit` and writes no rows

#### Scenario: Concurrent debits race

- **WHEN** two clients submit a debit for the full balance of the same account at the same instant
- **THEN** exactly one debit succeeds and the other is rejected with `type=https://api.project-seed.dev/problems/insufficient-funds` (or `503 RESOURCE_BUSY` with `Retry-After: 1` if the lock timeout fires first); the ledger contains only one corresponding entry
