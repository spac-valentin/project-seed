## ADDED Requirements

### Requirement: Append-only ledger entries

The system SHALL persist every monetary state change as an immutable row in `ledger_entry`. Rows MUST NOT be updated or deleted by any application code path. Each row MUST include `id` (UUID), `accountId` (UUID), `seqNo` (long, per-account monotonic ledger-chain sequence), `type` (`CREDIT | DEBIT | REVERSAL | INTEREST` — full enum reserved by this change; only `CREDIT` is written here, others by subsequent changes), `signedAmountMinor` (long; positive for credit, negative for debit/interest/reversal-of-credit), `currency` (ISO-4217), `balanceAfterMinor` (long), `effectiveOverdraftLimitMinor` (long; copy of the account's `overdraftLimitMinor` captured at insert time inside the locked critical section), `correlationId` (UUID, nullable; non-null only on `REVERSAL`), `idempotencyKey` (string, nullable), `actorId` (string), and `postedAt` (`Instant`, UTC). The table MUST enforce `CHECK (type IN ('REVERSAL', 'INTEREST') OR balanceAfterMinor >= -effectiveOverdraftLimitMinor)`. REVERSAL and INTEREST rows are exempt — corrections and accrual may legitimately push the balance past the limit.

#### Scenario: Update attempt rejected

- **WHEN** any application path attempts `UPDATE ledger_entry`
- **THEN** the operation is rejected by code review and ArchUnit rules (no such path exists); rows are write-once

#### Scenario: Row carries actor and timestamp

- **WHEN** a credit succeeds
- **THEN** the inserted ledger row records `actorId` equal to the upstream `X-Principal` header and `postedAt` equal to the server's UTC `Instant`

### Requirement: Per-account monotonic `seqNo`

The system SHALL assign each ledger row a `seqNo` that is strictly increasing per `accountId`, starting at `1`. The assignment MUST happen inside the same database transaction that holds the `SELECT … FOR UPDATE` lock on the account row. The combination `(accountId, seqNo)` MUST be UNIQUE. This sequence is used for ledger-chain integrity (used by `add-reconciliation`) and as the anchor for cursor pagination (used by `add-list-entries`). It is distinct from the per-account event sequence (`aggregateSeqNo` in `outbox-events`).

#### Scenario: Sequence per account

- **WHEN** an account has had three successful entries
- **THEN** their `seqNo` values are `1`, `2`, `3` in insertion order

#### Scenario: Independent accounts

- **WHEN** two different accounts each have one entry
- **THEN** each has `seqNo = 1`; sequences are not global

### Requirement: Cached balance updated atomically

The system SHALL update `account.balanceMinor` to equal `balanceAfterMinor` of the row being inserted, in the same database transaction as the ledger insert. The cached balance MUST never be observable in a state that does not match the latest `balanceAfterMinor` for that account, except in the brief window before transaction commit.

#### Scenario: Cached balance matches ledger

- **WHEN** a credit of `+100.00 EUR` is posted to an account with `balanceMinor=0`
- **THEN** after commit `account.balanceMinor == 10000` and the latest ledger row's `balanceAfterMinor == 10000`

### Requirement: Credit operation

The system SHALL expose `POST /api/v1/accounts/{id}/credit` accepting `{amount: Money, reason?: string}`. The endpoint requires `Idempotency-Key` and `X-Principal`. On success it MUST insert a `CREDIT` ledger row with `signedAmountMinor = +amount`, update the cached balance, and enqueue an `account.credited` event in the outbox — all in one transaction.

Credit MUST succeed on `OPEN` and `FROZEN` accounts. Credit on `CLOSED` accounts MUST be rejected with `409 Conflict` and `type=https://api.project-seed.dev/problems/account-closed`. `amount` MUST be strictly positive; non-positive amounts → `422 INVALID_AMOUNT`. `amount.currency` MUST equal the account's currency; otherwise `422 CURRENCY_MISMATCH`. `amount.amount` MUST have decimal scale equal to `currency.getDefaultFractionDigits()`; otherwise `422 INVALID_AMOUNT`. The amount MUST NOT exceed `account-service.limits.max-single-credit-minor`; otherwise `422 OVER_LIMIT`.

#### Scenario: Credit on open account

- **WHEN** the client posts `{"amount":{"amount":"50.00","currency":"EUR"}}` to an `OPEN` EUR account with balance `0`
- **THEN** the system returns `200 OK`, the ledger contains a new `CREDIT` row with `signedAmountMinor=5000` and `balanceAfterMinor=5000`, and `account.credited` is enqueued

#### Scenario: Credit on frozen account allowed

- **WHEN** the client credits a `FROZEN` account
- **THEN** the credit succeeds (frozen accounts accept credits)

#### Scenario: Credit on closed account rejected

- **WHEN** the client credits a `CLOSED` account
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/account-closed` and writes no rows

#### Scenario: Non-positive credit amount

- **WHEN** the client credits `{"amount":"0.00","currency":"EUR"}`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/invalid-amount`

#### Scenario: Wrong decimal scale

- **WHEN** the client credits `{"amount":"100.123","currency":"EUR"}` (EUR uses 2 fraction digits)
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/invalid-amount`

#### Scenario: Credit currency mismatch

- **WHEN** the client posts `{"amount":{"amount":"50.00","currency":"USD"}}` to a `EUR` account
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/currency-mismatch`

#### Scenario: Credit over cap

- **WHEN** the configured `max-single-credit-minor=100000000` and the client credits `200000000`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/over-limit` and writes no rows

### Requirement: Ledger reflects upstream actor

The system MUST persist `actorId` on every ledger row equal to the value of the `X-Principal` request header. For system-generated entries (e.g. the overdraft interest job introduced by `add-overdraft-interest`) the value MUST be a recognizable system identifier.

#### Scenario: Actor recorded

- **WHEN** a credit request carries `X-Principal: user:42`
- **THEN** the inserted CREDIT row has `actorId="user:42"`
