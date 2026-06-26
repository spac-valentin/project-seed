## ADDED Requirements

### Requirement: Open an account

The system SHALL expose `POST /api/v1/accounts` that creates a new account in status `OPEN` with a server-assigned UUID identifier. The request body MUST include `customerId` (string) and `currency` (ISO-4217 code) and MAY include `displayName` (non-empty string), `overdraftLimitMinor` (non-negative integer, default `0`), and `openingDeposit` (a `Money` value). The response status MUST be `201 Created` and the body MUST be the created account resource.

When `openingDeposit` is **absent**, the system MUST enqueue a single `account.opened` event with `aggregateSeqNo=1`.

When `openingDeposit` is **present**, the system MUST, in the same database transaction as the account row insert:
1. Insert a `CREDIT` ledger entry with `seqNo=1` and `idempotencyKey` equal to the open request's `Idempotency-Key` (so a replay of the open request never produces a second credit).
2. Enqueue two outbox events with consecutive event sequence: `account.opened` (`aggregateSeqNo=1`) followed by `account.credited` (`aggregateSeqNo=2`).

#### Scenario: Minimal valid open request

- **WHEN** a client sends `POST /api/v1/accounts` with body `{"customerId":"cust-1","currency":"EUR"}` and a valid `Idempotency-Key`
- **THEN** the system creates an account with `status=OPEN`, `currency=EUR`, `balanceMinor=0`, `overdraftLimitMinor=0`, and returns `201 Created` with the account resource

#### Scenario: Open with opening deposit posts a ledger CREDIT

- **WHEN** the request includes `openingDeposit = {"amount":"100.00","currency":"EUR"}` and `Idempotency-Key: <K>`
- **THEN** the system inserts a `CREDIT` ledger entry with `seqNo=1`, `signedAmountMinor=10000`, `balanceAfterMinor=10000`, and `idempotencyKey=<K>` in the same database transaction as the account row; the outbox contains an `account.opened` event with `aggregateSeqNo=1` and an `account.credited` event with `aggregateSeqNo=2`

#### Scenario: Open without deposit emits only opened

- **WHEN** the request omits `openingDeposit`
- **THEN** the outbox contains exactly one event: `account.opened` with `aggregateSeqNo=1`

#### Scenario: Currency not in ISO-4217

- **WHEN** the request body contains `"currency":"XYZ"`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/invalid-currency` and creates no account

#### Scenario: Negative overdraft limit

- **WHEN** the request body contains `"overdraftLimitMinor": -1`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/invalid-overdraft-limit` and creates no account

#### Scenario: Opening deposit currency mismatch

- **WHEN** the request body has `"currency":"EUR"` and `"openingDeposit":{"amount":"100.00","currency":"USD"}`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/currency-mismatch` and creates no account

### Requirement: Get an account

The system SHALL expose `GET /api/v1/accounts/{id}` returning the current account resource including `id`, `customerId`, `currency`, `displayName`, `status`, `balance` (as a `Money` value), `overdraftLimitMinor`, `openedAt`, `closedAt` (nullable), and `version`. Unknown id MUST return `404 Not Found` with `type=https://api.project-seed.dev/problems/account-not-found`.

#### Scenario: Account exists

- **WHEN** the client requests `GET /api/v1/accounts/{id}` for an existing account
- **THEN** the system returns `200 OK` with the account resource

#### Scenario: Account does not exist

- **WHEN** the client requests `GET /api/v1/accounts/{id}` for an unknown id
- **THEN** the system returns `404 Not Found` with `Content-Type: application/problem+json` and body `{"type":"https://api.project-seed.dev/problems/account-not-found", ...}`

### Requirement: List accounts

The system SHALL expose `GET /api/v1/accounts` supporting optional filters `customerId`, `status`, and `currency` and Spring `Pageable` parameters (`page`, `size`, `sort`). Filters are AND-combined. Default sort is `openedAt DESC`. Default page size is `50`. Maximum page size is `200`; values above MUST be clamped.

#### Scenario: Filter by customer

- **WHEN** the client requests `GET /api/v1/accounts?customerId=cust-1`
- **THEN** the system returns only accounts whose `customerId` equals `cust-1`

#### Scenario: Page size clamped

- **WHEN** the client requests `GET /api/v1/accounts?size=10000`
- **THEN** the system returns at most `200` items in the page

### Requirement: Freeze account

The system SHALL expose `POST /api/v1/accounts/{id}/freeze` transitioning an `OPEN` account to `FROZEN`. The request body MUST include a `reason` from the enum `{SUSPECTED_FRAUD, COURT_ORDER, KYC_INCOMPLETE, OPERATIONAL, OTHER}`. The endpoint MUST be idempotent on `Idempotency-Key`. While `FROZEN`, credit operations remain permitted; debit operations MUST be rejected with `type=https://api.project-seed.dev/problems/account-frozen`.

#### Scenario: Freeze open account

- **WHEN** the client posts a valid freeze on an `OPEN` account with `reason=SUSPECTED_FRAUD`
- **THEN** the account status transitions to `FROZEN` and an `account.frozen` event is enqueued in the outbox

#### Scenario: Freeze when already frozen

- **WHEN** the client posts a freeze on a `FROZEN` account with the same `Idempotency-Key` as the original freeze request
- **THEN** the system returns the cached `200 OK` response and does not emit a second event

#### Scenario: Invalid freeze reason

- **WHEN** the request body has `"reason":"BECAUSE"`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/invalid-state-transition` or a field-validation error and does not change status

### Requirement: Unfreeze account

The system SHALL expose `POST /api/v1/accounts/{id}/unfreeze` transitioning a `FROZEN` account back to `OPEN`. The body MUST include a `reason` from the same enum used by freeze. The endpoint MUST be idempotent on `Idempotency-Key`.

#### Scenario: Unfreeze frozen account

- **WHEN** the client posts a valid unfreeze on a `FROZEN` account
- **THEN** the account transitions to `OPEN` and an `account.unfrozen` event is enqueued in the outbox

#### Scenario: Unfreeze open account

- **WHEN** the client posts an unfreeze on an `OPEN` account
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/invalid-state-transition` and does not modify the account

### Requirement: Close account

The system SHALL expose `POST /api/v1/accounts/{id}/close` transitioning an `OPEN` or `FROZEN` account to `CLOSED`. Close MUST succeed only when `balanceMinor == 0`. The endpoint MUST be idempotent on `Idempotency-Key`. `CLOSED` accounts MUST reject all credit and debit operations with `type=https://api.project-seed.dev/problems/account-closed`. Reversal of pre-close entries remains allowed per the ledger capability.

#### Scenario: Close with zero balance

- **WHEN** the client posts a close on an account with `balanceMinor=0`
- **THEN** the account transitions to `CLOSED`, `closedAt` is set, and an `account.closed` event is enqueued

#### Scenario: Close with non-zero balance

- **WHEN** the client posts a close on an account with `balanceMinor != 0`
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/non-zero-balance-on-close` and does not change status

#### Scenario: Close terminal

- **WHEN** the client posts a credit on a `CLOSED` account
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/account-closed`

### Requirement: PATCH account

The system SHALL expose `PATCH /api/v1/accounts/{id}` accepting `application/merge-patch+json` (RFC 7396) with the patchable fields `overdraftLimitMinor` and `displayName` only. All other fields are immutable. `null` on a field means "no change"; an empty string for `displayName` MUST be rejected. Lowering `overdraftLimitMinor` below the current overdraft used (i.e., below `|min(0, balanceMinor)|`) MUST be rejected. The endpoint MUST be idempotent on `Idempotency-Key` and emit `account.overdraft_limit_changed` and/or `account.display_name_changed` events on changed fields.

JSON keys other than `overdraftLimitMinor` and `displayName` MUST be rejected with `422 Unprocessable Entity` and `type=https://api.project-seed.dev/problems/unsupported-patch-fields` — RFC 7396's "ignore unknown" is intentionally overridden in favor of strict banking conservatism.

A PATCH that does not change any field value (e.g., `displayName` patched to its current value, or all patch fields `null`) MUST still create an idempotency record (so retries return the cached response) but MUST NOT emit any outbox event; the response is `200 OK` with the unchanged resource.

#### Scenario: Raise overdraft limit

- **WHEN** the client patches `{"overdraftLimitMinor": 100000}` on an account whose current limit is `50000`
- **THEN** the account limit becomes `100000` and `account.overdraft_limit_changed` is enqueued with the previous and new values

#### Scenario: Lower overdraft below used amount

- **WHEN** the client patches `{"overdraftLimitMinor": 10000}` on an account whose `balanceMinor` is `-50000`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/overdraft-lower-than-used` and does not change the limit

#### Scenario: Change display name

- **WHEN** the client patches `{"displayName":"Vacation savings"}`
- **THEN** the account's `displayName` is updated and `account.display_name_changed` is enqueued

#### Scenario: Empty display name rejected

- **WHEN** the client patches `{"displayName":""}`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/invalid-display-name`

#### Scenario: Immutable field ignored

- **WHEN** the client patches `{"currency":"USD"}`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/unsupported-patch-fields` and does not modify the currency

#### Scenario: Unknown PATCH field rejected

- **WHEN** the client patches `{"displayName":"X","foo":"bar"}`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/unsupported-patch-fields` and does not modify the account

#### Scenario: No-op PATCH still idempotent, no event

- **WHEN** the client patches `{"displayName":"X"}` on an account whose current `displayName` is already `"X"`
- **THEN** the system returns `200 OK` with the unchanged resource, creates an idempotency record, and emits no outbox event

### Requirement: Account currency is immutable

The system MUST treat an account's `currency` as set-once at open and immutable for the lifetime of the account. No endpoint MAY change it. Any entry whose currency differs from the account's currency MUST be rejected.

#### Scenario: Currency-mismatched credit

- **WHEN** the client posts `POST /accounts/{id}/credit` with `Money(amount,currency=USD)` on a `EUR` account
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/currency-mismatch` and writes no ledger row

### Requirement: Valid lifecycle transitions only

The system MUST permit only the transitions `OPEN ⇄ FROZEN`, `OPEN → CLOSED`, and `FROZEN → CLOSED`. `CLOSED` is terminal and admits no further transitions.

#### Scenario: Reopen attempt rejected

- **WHEN** the client posts an unfreeze on a `CLOSED` account
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/invalid-state-transition`

### Requirement: Concurrency lock for mutations

The system MUST execute every mutating operation (open's first ledger insert if any, freeze, unfreeze, close, PATCH, credit, debit, reversal) inside a single database transaction that acquires a pessimistic row lock on the target account row (`SELECT … FOR UPDATE`) before reading the current state and before writing. `lock_timeout` MUST be configured to a finite value (default `5s`); on timeout the system MUST return `503 Service Unavailable` with `type=https://api.project-seed.dev/problems/resource-busy` and the response MUST include a `Retry-After: 1` header (value in seconds).

#### Scenario: Concurrent debits race

- **WHEN** two clients submit a debit for the full balance of the same account at the same instant
- **THEN** exactly one debit succeeds and the other is rejected with `type=https://api.project-seed.dev/problems/insufficient-funds`; the ledger contains only one corresponding entry

#### Scenario: Lock timeout

- **WHEN** an operation cannot acquire the row lock within `lock_timeout`
- **THEN** the system returns `503 Service Unavailable` with `type=https://api.project-seed.dev/problems/resource-busy`, includes a `Retry-After: 1` header, and writes no rows
