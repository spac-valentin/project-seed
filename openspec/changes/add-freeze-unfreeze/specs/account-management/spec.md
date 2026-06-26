## ADDED Requirements

### Requirement: Freeze account

The system SHALL expose `POST /api/v1/accounts/{id}/freeze` transitioning an `OPEN` account to `FROZEN`. The request body MUST include a `reason` from the enum `{SUSPECTED_FRAUD, COURT_ORDER, KYC_INCOMPLETE, OPERATIONAL, OTHER}`. The endpoint requires `Idempotency-Key` and `X-Principal` headers. The endpoint MUST be idempotent on `Idempotency-Key`. The system MUST enqueue `account.frozen` to the outbox in the same transaction as the status update, with monotonic `aggregateSeqNo`.

#### Scenario: Freeze open account

- **WHEN** the client posts a valid freeze on an `OPEN` account with `reason=SUSPECTED_FRAUD`
- **THEN** the account status transitions to `FROZEN` and an `account.frozen` event is enqueued

#### Scenario: Freeze when already frozen (same key)

- **WHEN** the client posts a freeze on a `FROZEN` account with the same `Idempotency-Key` as the original freeze request
- **THEN** the system returns the cached `200 OK` response and does not emit a second event

#### Scenario: Freeze when already frozen (different key)

- **WHEN** the client posts a freeze on a `FROZEN` account with a different `Idempotency-Key`
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/invalid-state-transition`

#### Scenario: Invalid freeze reason

- **WHEN** the request body has `"reason":"BECAUSE"`
- **THEN** the system returns `422 Unprocessable Entity` and does not change status

### Requirement: Unfreeze account

The system SHALL expose `POST /api/v1/accounts/{id}/unfreeze` transitioning a `FROZEN` account back to `OPEN`. The body MUST include a `reason` from the same enum used by freeze. The endpoint requires `Idempotency-Key` and `X-Principal`. The endpoint MUST be idempotent on `Idempotency-Key`. The system MUST enqueue `account.unfrozen` to the outbox in the same transaction.

#### Scenario: Unfreeze frozen account

- **WHEN** the client posts a valid unfreeze on a `FROZEN` account
- **THEN** the account transitions to `OPEN` and an `account.unfrozen` event is enqueued

#### Scenario: Unfreeze open account

- **WHEN** the client posts an unfreeze on an `OPEN` account
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/invalid-state-transition` and does not modify the account

## MODIFIED Requirements

### Requirement: Valid lifecycle transitions (initial seed)

The system MUST permit the transitions `OPEN ⇄ FROZEN`. The initial state is `OPEN` (from [add-open-account](../../../add-open-account/)). Other transitions are introduced by subsequent changes (`add-close-account`).

#### Scenario: Freeze + unfreeze cycle

- **WHEN** an `OPEN` account is frozen, then unfrozen
- **THEN** the status follows `OPEN → FROZEN → OPEN` and the outbox contains `account.frozen` then `account.unfrozen` events with strictly increasing `aggregateSeqNo`
