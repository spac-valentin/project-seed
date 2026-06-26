## ADDED Requirements

### Requirement: Open an account

The system SHALL expose `POST /api/v1/accounts` that creates a new account in status `OPEN` with a server-assigned UUID identifier. The request body MUST include `customerId` (string) and `currency` (ISO-4217 code) and MAY include `displayName` (non-empty string when present), `overdraftLimitMinor` (non-negative integer, default `0`), and `openingDeposit` (a `Money` value). The endpoint requires `Idempotency-Key` and `X-Principal` headers. The response status MUST be `201 Created` and the body MUST be the created `AccountResponse` (matching the shape from [add-get-account](../../../add-get-account/)).

The system MUST emit `account.opened` (with `aggregateSeqNo=1`) to the outbox in the same database transaction as the account row insert.

In this change, `openingDeposit` is **stub-rejected**: if present in the request, the system MUST return `400 Bad Request` with `type=https://api.project-seed.dev/problems/opening-deposit-not-yet-supported`. Full handling lands in [add-credit-account](../../../add-credit-account/), which extends this requirement to post a CREDIT ledger entry and emit `account.credited` alongside `account.opened`.

#### Scenario: Minimal valid open request

- **WHEN** a client sends `POST /api/v1/accounts` with body `{"customerId":"cust-1","currency":"EUR"}` and valid `Idempotency-Key` + `X-Principal` headers
- **THEN** the system creates an account with `status=OPEN`, `currency=EUR`, `balanceMinor=0`, `overdraftLimitMinor=0`, returns `201 Created` with the account resource, and enqueues a single `account.opened` event with `aggregateSeqNo=1`

#### Scenario: Currency not in ISO-4217

- **WHEN** the request body contains `"currency":"XYZ"`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/invalid-currency` and creates no account, no event

#### Scenario: Negative overdraft limit

- **WHEN** the request body contains `"overdraftLimitMinor": -1`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/invalid-overdraft-limit` and creates no account

#### Scenario: Opening deposit stub-rejected

- **WHEN** the request body contains a non-null `openingDeposit`
- **THEN** the system returns `400 Bad Request` with `type=https://api.project-seed.dev/problems/opening-deposit-not-yet-supported` and creates no account

#### Scenario: Missing X-Principal

- **WHEN** the client posts without the `X-Principal` header
- **THEN** the system returns `400 Bad Request` and creates no account

### Requirement: Concurrency lock for mutations

The system MUST execute every mutating operation (this change introduces open; subsequent changes add freeze, unfreeze, close, PATCH, credit, debit, reversal) inside a single database transaction that acquires a pessimistic row lock on the target `account` row (`SELECT … FOR UPDATE`, or the equivalent at-insert lock for open) and reads + increments `next_event_seq` atomically. `lock_timeout` MUST be configured to a finite value (default `5s`); on timeout the system MUST return `503 Service Unavailable` with `type=https://api.project-seed.dev/problems/resource-busy` and the response MUST include a `Retry-After: 1` header (value in seconds).

#### Scenario: Lock timeout

- **WHEN** an operation cannot acquire the row lock within `lock_timeout`
- **THEN** the system returns `503 Service Unavailable` with `type=https://api.project-seed.dev/problems/resource-busy`, includes a `Retry-After: 1` header, and writes no rows

### Requirement: Valid lifecycle transitions (initial seed)

Every freshly-opened account MUST start in status `OPEN`. This requirement is extended by subsequent changes (`add-freeze-unfreeze`, `add-close-account`) to introduce additional states and transition rules.

#### Scenario: New account starts OPEN

- **WHEN** an account is created via `POST /api/v1/accounts`
- **THEN** its `status` is `OPEN`
