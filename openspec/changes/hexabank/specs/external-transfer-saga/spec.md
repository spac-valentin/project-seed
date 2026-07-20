## ADDED Requirements

### Requirement: Initiate an external transfer
Transfer-service SHALL expose `POST /api/v1/transfers` with `transferType = "EXTERNAL"` that starts an orchestrated saga for cross-bank transfers. The initial response SHALL be `202 Accepted` with the transfer in `INITIATED` state; the saga proceeds asynchronously.

#### Scenario: External transfer accepted
- **WHEN** a client sends `POST /api/v1/transfers` with `{"transferType":"EXTERNAL","sourceAccountId":"<uuid>","targetBic":"BRDEROBU","targetIban":"RO49AAAA...","amountMinor":10000,"currency":"RON","idempotencyKey":"ext-1"}`
- **THEN** the response status SHALL be `202 Accepted`
- **THEN** the transfer record status SHALL be `INITIATED`

#### Scenario: Duplicate idempotency key is a no-op
- **WHEN** a client retries `POST /api/v1/transfers` with an already-used `idempotencyKey`
- **THEN** the response status SHALL be `202 Accepted`
- **THEN** no second saga SHALL start

### Requirement: Saga state machine transitions
Transfer-service SHALL manage the external transfer saga through the following states: `INITIATED → DEBITED → SUBMITTED → COMPLETED`. Failure paths: `INITIATED → FAILED` (debit failed), `SUBMITTED → COMPENSATION_PENDING → COMPENSATED` (payment failed, compensation succeeded), `SUBMITTED → COMPENSATION_PENDING → REQUIRES_MANUAL_REVIEW` (compensation also failed).

#### Scenario: Happy path — INITIATED → DEBITED → SUBMITTED → COMPLETED
- **WHEN** the saga debit succeeds, the payment gateway accepts the instruction, and a `PaymentSettled` event arrives
- **THEN** the transfer status SHALL transition through `INITIATED → DEBITED → SUBMITTED → COMPLETED` in order

#### Scenario: Debit fails → FAILED (no compensation)
- **WHEN** account-service returns `422` (insufficient funds) or `404` (account not found) on the debit step
- **THEN** the transfer status SHALL transition to `FAILED`
- **THEN** no compensation step SHALL be triggered (nothing to reverse)

#### Scenario: Payment fails → COMPENSATION_PENDING → COMPENSATED
- **WHEN** a `PaymentFailed` event arrives and the compensation credit succeeds
- **THEN** the transfer status SHALL transition from `SUBMITTED` to `COMPENSATION_PENDING` to `COMPENSATED`
- **THEN** the source account balance SHALL be restored to its pre-saga value

#### Scenario: Compensation also fails → REQUIRES_MANUAL_REVIEW
- **WHEN** a `PaymentFailed` event arrives and all retry attempts for the compensation credit are exhausted
- **THEN** the transfer status SHALL transition to `REQUIRES_MANUAL_REVIEW`
- **THEN** the system SHALL log an ERROR-level alert with transfer id and failure details
- **THEN** no further automated state transition SHALL occur from `REQUIRES_MANUAL_REVIEW`

#### Scenario: Duplicate PaymentSettled event is a no-op
- **WHEN** a `PaymentSettled` event arrives for a transfer already in `COMPLETED` state
- **THEN** the idempotent consumer SHALL detect the duplicate and perform no state transition

### Requirement: Saga step 1 — debit source account
Transfer-service SHALL call `POST /api/v1/transfers/execute-debit` on account-service with `idempotencyKey = transferId + "-debit"`, applying the full Resilience4j stack (bulkhead → circuit breaker → retry → timeout). On success, the transfer moves to `DEBITED`.

#### Scenario: Debit succeeds with retry
- **WHEN** account-service is transiently unavailable on the first attempt but succeeds on retry
- **THEN** the transfer SHALL reach `DEBITED` state after the successful retry

#### Scenario: Debit fails after all retries
- **WHEN** all retry attempts for the debit call are exhausted
- **THEN** the transfer SHALL move to `FAILED` with no compensation needed

### Requirement: Saga step 2 — submit payment instruction
Transfer-service SHALL call `POST /api/v1/instructions` on payment-gateway-service with `idempotencyKey = transferId + "-submit"`, applying the full Resilience4j stack. On success (202 Accepted), the transfer moves to `SUBMITTED`. Transfer-service then waits for an async `PaymentSettled` or `PaymentFailed` Pub/Sub event.

#### Scenario: Gateway accepts instruction
- **WHEN** payment-gateway-service returns `202 Accepted`
- **THEN** the transfer SHALL move to `SUBMITTED`

#### Scenario: Gateway unavailable → COMPENSATION_PENDING
- **WHEN** all retry attempts for the gateway call are exhausted
- **THEN** the transfer SHALL move to `COMPENSATION_PENDING`
- **THEN** transfer-service SHALL initiate the compensation credit

### Requirement: Saga compensation — credit source account
Transfer-service SHALL call `POST /api/v1/transfers/execute-credit` on account-service with `idempotencyKey = transferId + "-compensate"`, applying the full Resilience4j stack. On success, the transfer moves to `COMPENSATED`. On exhausted retries, the transfer moves to `REQUIRES_MANUAL_REVIEW`.

#### Scenario: Compensation succeeds
- **WHEN** account-service successfully credits the source account back
- **THEN** the transfer SHALL move to `COMPENSATED`

#### Scenario: Compensation retries exhausted
- **WHEN** all retry attempts for the compensation credit fail
- **THEN** the transfer SHALL move to `REQUIRES_MANUAL_REVIEW`
- **THEN** an ERROR-level log entry SHALL be written with full context (transferId, amounts, failure reason)

### Requirement: Publish saga events via transactional outbox
Transfer-service SHALL write `TransferCompleted` or `TransferFailed` events to the `outbox_events` table atomically with each terminal state transition (`COMPLETED`, `COMPENSATED`, `REQUIRES_MANUAL_REVIEW`). The Spring Integration poller publishes them to `transfer-events`.

#### Scenario: COMPLETED triggers TransferCompleted event
- **WHEN** the saga reaches `COMPLETED`
- **THEN** a `TransferCompleted` event SHALL appear in `outbox_events` and be published to `transfer-events`

#### Scenario: COMPENSATED triggers TransferFailed event
- **WHEN** the saga reaches `COMPENSATED`
- **THEN** a `TransferFailed` event with `reason = "PAYMENT_REJECTED_COMPENSATED"` SHALL appear in `outbox_events` and be published to `transfer-events`
