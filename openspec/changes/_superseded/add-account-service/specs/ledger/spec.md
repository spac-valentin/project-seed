## ADDED Requirements

### Requirement: Append-only ledger entries

The system SHALL persist every monetary state change as an immutable row in `ledger_entry`. Rows MUST NOT be updated or deleted by any application code path. Each row MUST include `id` (UUID), `accountId` (UUID), `seqNo` (long, per-account monotonic ledger-chain sequence — see "Per-account monotonic `seqNo`" requirement), `type` (`CREDIT | DEBIT | REVERSAL | INTEREST`), `signedAmountMinor` (long; positive for credit, negative for debit/interest/reversal-of-credit), `currency` (ISO-4217), `balanceAfterMinor` (long), `effectiveOverdraftLimitMinor` (long; copy of the account's `overdraftLimitMinor` captured at insert time inside the locked critical section), `correlationId` (UUID, nullable; non-null only on `REVERSAL`), `idempotencyKey` (string, nullable), `actorId` (string), and `postedAt` (`Instant`, UTC). The table MUST enforce a `CHECK` constraint `type IN ('REVERSAL', 'INTEREST') OR balanceAfterMinor >= -effectiveOverdraftLimitMinor`. REVERSAL and INTEREST rows are exempt from the constraint because corrections (D13) and overdraft-interest accrual (D14) may legitimately push the balance past the limit; the in-service guards and the `account.reversal_overdraft_breach` event surface the breach operationally.

#### Scenario: Update attempt rejected

- **WHEN** any application path attempts `UPDATE ledger_entry SET signed_amount_minor = ...`
- **THEN** the operation is rejected at the application layer (no such code path exists) and would be rejected at the audit layer (ledger rows are write-once by code review and ArchUnit rules)

#### Scenario: Row carries actor and timestamp

- **WHEN** a credit succeeds
- **THEN** the inserted ledger row records `actorId` equal to the upstream `X-Principal` header and `postedAt` equal to the server's UTC `Instant`

### Requirement: Per-account monotonic `seqNo`

The system SHALL assign each ledger row a `seqNo` that is strictly increasing per `accountId`, starting at `1`. The assignment MUST happen inside the same database transaction that holds the `SELECT … FOR UPDATE` lock on the account row. The combination `(accountId, seqNo)` MUST be UNIQUE. This sequence is the **ledger-chain sequence**, used for the chain-integrity check in `reconciliation` (`balance_after[n] = balance_after[n-1] + signed[n]`) and as the anchor for cursor pagination on `GET /accounts/{id}/entries`. It is distinct from the per-account event sequence (`aggregateSeqNo` in `outbox-events`) that orders outbound events for consumers; lifecycle events (freeze, unfreeze, PATCH, etc.) do not produce ledger rows and therefore do not consume ledger `seqNo` values.

#### Scenario: Sequence per account

- **WHEN** an account has had three successful entries
- **THEN** their `seqNo` values are `1`, `2`, `3` in insertion order

#### Scenario: Independent accounts

- **WHEN** two different accounts each have one entry
- **THEN** each has `seqNo = 1`; sequences are not global

### Requirement: Cached balance updated atomically

The system SHALL update `account.balanceMinor` to equal `balanceAfterMinor` of the row being inserted, in the same database transaction as the ledger insert. The cached balance MUST never be observable in a state that does not match the latest `balanceAfterMinor` for that account, except in the brief window before transaction commit, which is not externally visible.

#### Scenario: Cached balance matches ledger

- **WHEN** a credit of `+100.00 EUR` is posted to an account with `balanceMinor=0`
- **THEN** after commit `account.balanceMinor == 10000` and the latest ledger row's `balanceAfterMinor == 10000`

### Requirement: Credit operation

The system SHALL expose `POST /api/v1/accounts/{id}/credit` accepting `{amount: Money, reason?: string}`. On success it MUST insert a `CREDIT` ledger row with `signedAmountMinor = +amount`, update the cached balance, and enqueue an `account.credited` event in the outbox — all in one transaction. Credit MUST succeed on `OPEN` and `FROZEN` accounts. Credit on `CLOSED` accounts MUST be rejected with `type=https://api.project-seed.dev/problems/account-closed`. `amount` MUST be strictly positive; non-positive amounts MUST be rejected with `type=https://api.project-seed.dev/problems/invalid-amount`. `amount.currency` MUST equal the account's currency; otherwise `type=https://api.project-seed.dev/problems/currency-mismatch`. `amount.amount` MUST decimal-scale equal `currency.getDefaultFractionDigits()`; otherwise `type=https://api.project-seed.dev/problems/invalid-amount`. The endpoint MUST require an `Idempotency-Key` header.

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

### Requirement: Debit operation

The system SHALL expose `POST /api/v1/accounts/{id}/debit` with the same shape and validation as credit, but inserting a `DEBIT` row with `signedAmountMinor = -amount`. Debit MUST succeed only when `balanceAfterMinor >= -overdraftLimitMinor`; otherwise the system MUST return `409 Conflict` with `type=https://api.project-seed.dev/problems/insufficient-funds` and write no rows. Debit MUST be rejected on `FROZEN` accounts with `type=https://api.project-seed.dev/problems/account-frozen` and on `CLOSED` accounts with `type=https://api.project-seed.dev/problems/account-closed`.

#### Scenario: Debit within balance

- **WHEN** the client debits `50.00 EUR` from an account with balance `100.00 EUR`
- **THEN** the new balance is `50.00 EUR`, the ledger has a `DEBIT` row with `signedAmountMinor=-5000` and `balanceAfterMinor=5000`, and `account.debited` is enqueued

#### Scenario: Debit using overdraft

- **WHEN** the client debits `150.00 EUR` from an account with balance `100.00 EUR` and `overdraftLimitMinor=10000` (1.00 limit … i.e. allows down to -100.00)
- **THEN** the debit succeeds; new `balanceMinor = -5000`

#### Scenario: Debit exceeding overdraft

- **WHEN** the client debits `200.00 EUR` from an account with balance `0` and `overdraftLimitMinor=10000`
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/insufficient-funds` and writes no rows

#### Scenario: Debit on frozen account

- **WHEN** the client debits a `FROZEN` account
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/account-frozen`

### Requirement: Reversal operation

The system SHALL expose `POST /api/v1/accounts/{id}/reversal` accepting `{originalEntryId, reason}`. On success it MUST insert a new ledger row of `type=REVERSAL` with `signedAmountMinor = -original.signedAmountMinor`, `correlationId = original.id`, update the cached balance, and enqueue an `account.reversed` event. The endpoint MUST be idempotent on `Idempotency-Key`. `correlationId` MUST be UNIQUE across rows where `type=REVERSAL`, preventing a second reversal of the same original. Reversing a `REVERSAL` MUST be rejected at the application layer with `type=https://api.project-seed.dev/problems/already-reversed`. If two distinct reversal requests (different `Idempotency-Key` values) target the same `originalEntryId`, the second insert MUST fail the `UNIQUE (correlation_id) WHERE type=REVERSAL` constraint; the application MUST map the resulting database error to `409 Conflict` with `type=https://api.project-seed.dev/problems/already-reversed` — the same code returned by the application-layer guard, so callers see consistent error semantics regardless of which layer caught the duplicate. A reversal that would push `balanceAfterMinor` below `-overdraftLimitMinor` MUST still succeed (corrections win over limits) and MUST additionally enqueue a `account.reversal_overdraft_breach` warning event. When the target account is in `CLOSED` status, the reversal MUST still succeed; the account MUST remain `CLOSED` (no status transition), and if the resulting `balanceAfterMinor` is non-zero the system MUST additionally enqueue an `account.closed_with_residual` event.

#### Scenario: Reversal of a credit

- **WHEN** the client posts a reversal of a `CREDIT` entry whose `signedAmountMinor=5000`
- **THEN** a new `REVERSAL` row is inserted with `signedAmountMinor=-5000` and `correlationId` equal to the original entry's id; the cached balance decreases by `5000`; `account.reversed` is enqueued

#### Scenario: Double reversal rejected

- **WHEN** the client reverses an entry that already has a reversal pointing to it
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/already-reversed`

#### Scenario: Reversal of a reversal rejected

- **WHEN** the client posts a reversal whose `originalEntryId` points to a row whose `type=REVERSAL`
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/already-reversed`

#### Scenario: Reversal breaches overdraft

- **WHEN** reversing a credit would drop the cached balance below `-overdraftLimitMinor`
- **THEN** the reversal still succeeds, `account.reversed` is enqueued, and an additional `account.reversal_overdraft_breach` warning event is enqueued

#### Scenario: Reversal on closed account allowed

- **WHEN** the client reverses an entry on a `CLOSED` account (correction discovered post-close)
- **THEN** the reversal succeeds; the account stays `CLOSED`; if the resulting balance is non-zero, an `account.closed_with_residual` event is enqueued alongside the standard `account.reversed` event

### Requirement: List ledger entries with cursor pagination

The system SHALL expose `GET /api/v1/accounts/{id}/entries` returning ledger entries newest-first using opaque cursor pagination keyed on `seqNo`. Supported query parameters: `cursor` (opaque base64-encoded JSON `{seq: <long>}`), `limit` (default `50`, max `200`, clamped), `type` (repeatable; one of `CREDIT | DEBIT | REVERSAL | INTEREST`), `from` (inclusive `Instant`), `to` (exclusive `Instant`). The response MUST include `entries` and `nextCursor` (string or `null`).

The `cursor` value encodes **only** `{seq: <long>}` — filters (`type`, `from`, `to`) are NOT encoded in the cursor. Clients MUST repeat the same filter parameters on every subsequent page request; if a client requests page N+1 with a different filter set, the result is well-defined but represents a fresh filtered scan from that cursor, not a continuation of the original filtered stream.

#### Scenario: First page

- **WHEN** the client requests `GET /accounts/{id}/entries?limit=50` for an account with 200 entries
- **THEN** the response contains the 50 most recent entries (highest `seqNo` first) and a non-null `nextCursor`

#### Scenario: Subsequent page is stable under writes

- **WHEN** new entries are appended between two paginated requests, the second request continues from the `nextCursor` of the first
- **THEN** the second response contains only entries with `seqNo` strictly less than the cursor's `seq`, never duplicating or skipping entries

#### Scenario: Filter by type

- **WHEN** the client requests `?type=CREDIT&type=DEBIT`
- **THEN** the response excludes `REVERSAL` and `INTEREST` entries

#### Scenario: Limit clamped

- **WHEN** the client requests `?limit=10000`
- **THEN** the system returns at most `200` entries

#### Scenario: Filters not encoded in cursor

- **WHEN** the client requests page 1 with `?type=CREDIT&limit=50` and page 2 with the returned `nextCursor` but without `type=CREDIT`
- **THEN** the second response includes entries of all types from that cursor onward; the client is responsible for repeating `type=CREDIT` to preserve the filter across pages

### Requirement: Service-level per-operation caps

The system MUST enforce configurable per-operation maximums `account-service.limits.max-single-credit-minor` and `max-single-debit-minor`. Requests whose `amount.minorUnits` exceeds the relevant cap MUST be rejected with `type=https://api.project-seed.dev/problems/over-limit`.

#### Scenario: Credit over cap

- **WHEN** the configured `max-single-credit-minor=100000000` and the client credits `200000000`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/over-limit` and writes no rows

### Requirement: Ledger reflects upstream actor

The system MUST persist `actorId` on every ledger row equal to the value of the `X-Principal` request header. For system-generated entries (e.g., overdraft interest) the value MUST be a recognizable system identifier (e.g., `system:overdraft-interest`).

#### Scenario: Actor recorded

- **WHEN** a debit request carries `X-Principal: user:42`
- **THEN** the inserted DEBIT row has `actorId="user:42"`
