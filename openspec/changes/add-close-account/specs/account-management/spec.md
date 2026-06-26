## ADDED Requirements

### Requirement: Close account

The system SHALL expose `POST /api/v1/accounts/{id}/close` transitioning an `OPEN` or `FROZEN` account to `CLOSED`. The endpoint requires `Idempotency-Key` and `X-Principal`. Close MUST succeed only when `balanceMinor == 0`; otherwise the system MUST return `409 Conflict` with `type=https://api.project-seed.dev/problems/non-zero-balance-on-close`. The endpoint MUST be idempotent on `Idempotency-Key`. On success, `closed_at` MUST be set to the server's UTC `Instant`. The system MUST enqueue `account.closed` to the outbox in the same transaction, carrying `previousStatus` so consumers can distinguish closures from `OPEN` versus `FROZEN`.

#### Scenario: Close with zero balance from OPEN

- **WHEN** the client posts a close on an `OPEN` account with `balanceMinor=0`
- **THEN** the account transitions to `CLOSED`, `closedAt` is set, and an `account.closed` event is enqueued with `previousStatus=OPEN`

#### Scenario: Close with zero balance from FROZEN

- **WHEN** the client posts a close on a `FROZEN` account with `balanceMinor=0`
- **THEN** the account transitions to `CLOSED`, `closedAt` is set, and an `account.closed` event is enqueued with `previousStatus=FROZEN`

#### Scenario: Close with non-zero balance

- **WHEN** the client posts a close on an account with `balanceMinor != 0`
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/non-zero-balance-on-close` and does not change status

#### Scenario: Close on closed account

- **WHEN** the client posts a close on a `CLOSED` account with the same `Idempotency-Key` as the original close
- **THEN** the system returns the cached `200 OK` response

#### Scenario: Close on closed account with different key

- **WHEN** the client posts a close on a `CLOSED` account with a different `Idempotency-Key`
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/invalid-state-transition`

## MODIFIED Requirements

### Requirement: Valid lifecycle transitions (initial seed)

The system MUST permit only the transitions `OPEN ⇄ FROZEN`, `OPEN → CLOSED`, and `FROZEN → CLOSED`. `CLOSED` is terminal and admits no further transitions (including no reopen). Future changes (`add-reverse-entry`) may permit ledger writes on `CLOSED` accounts for corrections, but they MUST NOT cause a status change.

#### Scenario: Reopen attempt rejected

- **WHEN** the client posts an unfreeze on a `CLOSED` account
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/invalid-state-transition`

#### Scenario: Re-close attempt rejected

- **WHEN** the client posts a close on a `CLOSED` account with a different `Idempotency-Key`
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/invalid-state-transition`
