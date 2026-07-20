## ADDED Requirements

### Requirement: Initiate an internal transfer
Transfer-service SHALL expose `POST /api/v1/transfers` with `transferType = "INTERNAL"` that synchronously debits the source account and credits the target account by calling `POST /api/v1/transfers/execute` on account-service. The transfer record SHALL be persisted as `COMPLETED` on success or `FAILED` on any error.

#### Scenario: Successful internal transfer
- **WHEN** a client sends `POST /api/v1/transfers` with `{"transferType":"INTERNAL","sourceAccountId":"<uuid>","targetAccountId":"<uuid>","amountMinor":500,"idempotencyKey":"txn-1"}`
- **THEN** the response status SHALL be `202 Accepted`
- **THEN** the transfer record status SHALL be `COMPLETED`
- **THEN** account-service SHALL reflect the debited source and credited target balances

#### Scenario: Insufficient funds → transfer FAILED
- **WHEN** account-service returns `422` for the execute call
- **THEN** the response status SHALL be `422 Unprocessable Entity`
- **THEN** the transfer record status SHALL be `FAILED` with reason `INSUFFICIENT_FUNDS`

#### Scenario: Source account not found → transfer FAILED
- **WHEN** account-service returns `404` for the source account
- **THEN** the response status SHALL be `404 Not Found`
- **THEN** the transfer record status SHALL be `FAILED` with reason `ACCOUNT_NOT_FOUND`

#### Scenario: Duplicate idempotency key returns same result
- **WHEN** a client retries `POST /api/v1/transfers` with an already-used `idempotencyKey`
- **THEN** the response status SHALL be `202 Accepted`
- **THEN** no second balance mutation SHALL occur

### Requirement: Resilience4j stack on account-service calls
Transfer-service SHALL apply a Resilience4j decorator stack — Bulkhead → Circuit Breaker → Retry → Timeout (outermost to innermost) — on every outbound call to account-service.

#### Scenario: Transient 503 triggers retry and succeeds
- **WHEN** account-service returns `503` on the first attempt but `200` on a subsequent retry
- **THEN** transfer-service SHALL retry up to the configured `maxAttempts` (default 3) with exponential backoff
- **THEN** the transfer SHALL complete successfully if a retry succeeds

#### Scenario: Persistent 503 exhausts retries → transfer FAILED
- **WHEN** account-service consistently returns `503` across all retry attempts
- **THEN** transfer-service SHALL mark the transfer as `FAILED` with reason `UPSTREAM_UNAVAILABLE`
- **THEN** the response to the original client SHALL be `503 Service Unavailable`

#### Scenario: Timeout fires on a slow account-service call
- **WHEN** account-service takes longer than the configured timeout (default 2 s)
- **THEN** Resilience4j Timeout SHALL cancel the call
- **THEN** Retry SHALL treat a timeout as a retryable error (same as transient 5xx)

#### Scenario: Circuit breaker opens after failure threshold
- **WHEN** account-service failure rate exceeds the configured threshold (default 50% over 10 calls)
- **THEN** the circuit breaker SHALL open and subsequent requests SHALL be rejected immediately with `503` without calling account-service
- **THEN** the circuit breaker SHALL transition to half-open after the configured wait duration and allow a probe request through

#### Scenario: Bulkhead rejects excess concurrent calls
- **WHEN** the number of concurrent in-flight calls to account-service exceeds `maxConcurrentCalls` (default 10)
- **THEN** additional calls SHALL be rejected with a `BulkheadFullException`
- **THEN** the transfer SHALL be recorded as `FAILED` with reason `CAPACITY_EXCEEDED`

### Requirement: Publish TransferCompleted event via transactional outbox
Transfer-service SHALL write a `TransferCompleted` event to the `outbox_events` table in the same DB transaction that persists the `COMPLETED` transfer record. A Spring Integration poller SHALL read unpublished outbox entries and publish them to Pub/Sub topic `transfer-events`.

#### Scenario: Outbox entry written on completion
- **WHEN** an internal transfer completes successfully
- **THEN** an `outbox_events` row SHALL be inserted with `event_type = "TransferCompleted"` and `published = false` in the same transaction

#### Scenario: Spring Integration poller publishes and marks as published
- **WHEN** the poller runs and finds unpublished outbox entries
- **THEN** each entry SHALL be published to Pub/Sub topic `transfer-events`
- **THEN** the `published` flag SHALL be set to `true` after successful publish

#### Scenario: Poller retries on publish failure
- **WHEN** the Pub/Sub publish call fails transiently
- **THEN** the outbox row SHALL remain `published = false`
- **THEN** the next poller cycle SHALL retry publication

### Requirement: Retrieve transfer status
Transfer-service SHALL expose `GET /api/v1/transfers/{id}` that returns the transfer record including `status`, `transferType`, `sourceAccountId`, `targetAccountId`, `amountMinor`, and `createdAt`.

#### Scenario: Existing transfer returned
- **WHEN** a client sends `GET /api/v1/transfers/{id}` for an existing transfer
- **THEN** the response status SHALL be `200 OK` with the full transfer record

#### Scenario: Non-existent transfer returns 404
- **WHEN** the transfer id does not exist
- **THEN** the response status SHALL be `404 Not Found`
