## ADDED Requirements

### Requirement: Accept payment instruction
Payment-gateway-service SHALL expose `POST /api/v1/instructions` that accepts a payment instruction from transfer-service, persists it, and returns `202 Accepted`. The endpoint SHALL enforce idempotency via a client-supplied `idempotencyKey`.

#### Scenario: Successful instruction acceptance
- **WHEN** transfer-service calls `POST /api/v1/instructions` with `{"transferId":"<uuid>","targetBic":"BRDEROBU","targetIban":"RO49AAAA...","amountMinor":10000,"currency":"RON","idempotencyKey":"<transferId>-submit"}`
- **THEN** the response status SHALL be `202 Accepted`
- **THEN** the instruction SHALL be persisted with `status = PENDING`

#### Scenario: Duplicate idempotency key returns same response
- **WHEN** transfer-service retries `POST /api/v1/instructions` with an already-used `idempotencyKey`
- **THEN** the response status SHALL be `202 Accepted`
- **THEN** no second instruction record SHALL be created

#### Scenario: Missing required fields returns 400
- **WHEN** the request body is missing `transferId`, `amountMinor`, or `idempotencyKey`
- **THEN** the response status SHALL be `400 Bad Request`

### Requirement: Simulate external payment rail processing
Payment-gateway-service SHALL asynchronously simulate external payment rail processing after accepting an instruction. In the `local` profile the simulation SHALL always succeed within a configurable delay (default 2 s). In the `test` profile a stub SHALL allow controlling success/failure per instruction.

#### Scenario: Simulated settlement succeeds (local profile)
- **WHEN** `spring.profiles.active = local` and an instruction is accepted
- **THEN** after the configured delay the instruction status SHALL transition to `SETTLED`
- **THEN** a `PaymentSettled` event SHALL be written to the outbox

#### Scenario: Simulated settlement fails (test stub)
- **WHEN** the test stub is configured to fail for a given `transferId`
- **THEN** the instruction status SHALL transition to `FAILED`
- **THEN** a `PaymentFailed` event SHALL be written to the outbox

### Requirement: Publish settlement results via transactional outbox
Payment-gateway-service SHALL write `PaymentSettled` or `PaymentFailed` events to the `outbox_events` table in the same DB transaction that records the settlement result. A Spring Integration poller SHALL publish them to Pub/Sub topic `payment-events`.

#### Scenario: PaymentSettled event published on success
- **WHEN** the simulated rail reports settlement success
- **THEN** an `outbox_events` row with `event_type = "PaymentSettled"` and `transfer_id` SHALL be inserted (unpublished)
- **THEN** the Spring Integration poller SHALL publish it to `payment-events` and mark `published = true`

#### Scenario: PaymentFailed event published on failure
- **WHEN** the simulated rail reports settlement failure
- **THEN** an `outbox_events` row with `event_type = "PaymentFailed"` and `failureReason` SHALL be inserted
- **THEN** the poller SHALL publish it to `payment-events`

#### Scenario: Poller retries on publish failure
- **WHEN** the Pub/Sub publish call fails transiently
- **THEN** the outbox row SHALL remain `published = false`
- **THEN** the next poller cycle SHALL retry without duplicating the event

### Requirement: Retrieve instruction status
Payment-gateway-service SHALL expose `GET /api/v1/instructions/{transferId}` that returns the current instruction status and settlement result.

#### Scenario: Existing instruction returned
- **WHEN** a client sends `GET /api/v1/instructions/{transferId}`
- **THEN** the response status SHALL be `200 OK` with `transferId`, `status`, `idempotencyKey`, `settledAt` (nullable), and `failureReason` (nullable)

#### Scenario: Non-existent instruction returns 404
- **WHEN** the `transferId` does not correspond to any instruction
- **THEN** the response status SHALL be `404 Not Found`
