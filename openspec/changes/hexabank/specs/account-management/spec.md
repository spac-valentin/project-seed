## ADDED Requirements

### Requirement: Open a bank account
The service SHALL expose `POST /api/v1/accounts` that creates a new bank account with a zero initial balance and returns the created account resource with HTTP `201 Created`.

#### Scenario: Successful account creation
- **WHEN** a client sends `POST /api/v1/accounts` with a valid `{"ownerName": "Alice"}` body
- **THEN** the response status SHALL be `201 Created`
- **THEN** the response body SHALL contain a generated `id` (UUID), `ownerName`, `balanceMinor` equal to `0`, `currency` defaulting to `"RON"`, and `status` equal to `"ACTIVE"`
- **THEN** the account SHALL be persisted in the database and retrievable via `GET /api/v1/accounts/{id}`

#### Scenario: Missing required field returns 400
- **WHEN** a client sends `POST /api/v1/accounts` with an empty body or missing `ownerName`
- **THEN** the response status SHALL be `400 Bad Request`
- **THEN** the response body SHALL contain a machine-readable error code and a human-readable message

### Requirement: Retrieve a bank account
The service SHALL expose `GET /api/v1/accounts/{id}` that returns the account resource for the given UUID.

#### Scenario: Existing account returned
- **WHEN** a client sends `GET /api/v1/accounts/{id}` for an existing account
- **THEN** the response status SHALL be `200 OK`
- **THEN** the response body SHALL contain `id`, `ownerName`, `balanceMinor`, `currency`, and `status`

#### Scenario: Non-existent account returns 404
- **WHEN** a client sends `GET /api/v1/accounts/{id}` for an id that does not exist
- **THEN** the response status SHALL be `404 Not Found`

### Requirement: List bank accounts
The service SHALL expose `GET /api/v1/accounts` that returns all accounts as a JSON array.

#### Scenario: Returns all accounts
- **WHEN** a client sends `GET /api/v1/accounts`
- **THEN** the response status SHALL be `200 OK`
- **THEN** the response body SHALL be a JSON array containing all existing account resources

#### Scenario: Empty list when no accounts exist
- **WHEN** no accounts have been created
- **THEN** `GET /api/v1/accounts` SHALL return `200 OK` with an empty JSON array `[]`

### Requirement: Close a bank account
The service SHALL expose `DELETE /api/v1/accounts/{id}` that transitions the account to `CLOSED` status. Closed accounts MAY NOT be debited or credited.

#### Scenario: Successful account closure
- **WHEN** a client sends `DELETE /api/v1/accounts/{id}` for an `ACTIVE` account
- **THEN** the response status SHALL be `204 No Content`
- **THEN** the account `status` SHALL be `"CLOSED"` in subsequent `GET` responses

#### Scenario: Closing an already-closed account returns 409
- **WHEN** a client sends `DELETE /api/v1/accounts/{id}` for an account already in `CLOSED` status
- **THEN** the response status SHALL be `409 Conflict`

### Requirement: Debit an account
The service SHALL expose `POST /api/v1/accounts/{id}/debit` that atomically checks available balance and reduces `balanceMinor` by the requested amount using pessimistic locking (`SELECT FOR UPDATE`). The endpoint SHALL enforce idempotency via a client-supplied `idempotencyKey`.

#### Scenario: Successful debit
- **WHEN** a client sends `POST /api/v1/accounts/{id}/debit` with `{"amountMinor": 500, "idempotencyKey": "key-1"}`
- **THEN** the account balance is sufficient
- **THEN** the response status SHALL be `200 OK`
- **THEN** the response body SHALL contain the updated `balanceMinor`
- **THEN** the account `balanceMinor` in the DB SHALL be reduced by `500`

#### Scenario: Insufficient funds returns 422
- **WHEN** a client sends a debit request where `amountMinor` exceeds `balanceMinor`
- **THEN** the response status SHALL be `422 Unprocessable Entity`
- **THEN** the balance SHALL remain unchanged

#### Scenario: Duplicate idempotency key returns same result
- **WHEN** a client sends `POST /api/v1/accounts/{id}/debit` with an `idempotencyKey` already used for the same account and amount
- **THEN** the response status SHALL be `200 OK`
- **THEN** the balance SHALL NOT be debited a second time

#### Scenario: Debit on closed account returns 409
- **WHEN** a client sends a debit request for a `CLOSED` account
- **THEN** the response status SHALL be `409 Conflict`

#### Scenario: Negative or zero amount returns 400
- **WHEN** a client sends a debit request with `amountMinor` ≤ 0
- **THEN** the response status SHALL be `400 Bad Request`

### Requirement: Credit an account
The service SHALL expose `POST /api/v1/accounts/{id}/credit` that atomically increases `balanceMinor` by the requested amount using pessimistic locking. The endpoint SHALL enforce idempotency via a client-supplied `idempotencyKey`.

#### Scenario: Successful credit
- **WHEN** a client sends `POST /api/v1/accounts/{id}/credit` with `{"amountMinor": 1000, "idempotencyKey": "key-2"}`
- **THEN** the response status SHALL be `200 OK`
- **THEN** the account `balanceMinor` in the DB SHALL be increased by `1000`

#### Scenario: Duplicate idempotency key returns same result
- **WHEN** a client sends `POST /api/v1/accounts/{id}/credit` with an `idempotencyKey` already used for the same account and amount
- **THEN** the response status SHALL be `200 OK`
- **THEN** the balance SHALL NOT be credited a second time

#### Scenario: Credit on closed account returns 409
- **WHEN** a client sends a credit request for a `CLOSED` account
- **THEN** the response status SHALL be `409 Conflict`

### Requirement: Execute atomic internal transfer on account-service
The service SHALL expose `POST /api/v1/transfers/execute` that debits the source account and credits the target account in a single DB transaction using `SELECT FOR UPDATE` on both accounts. This endpoint is called by transfer-service and is NOT exposed to end-clients.

#### Scenario: Successful atomic transfer
- **WHEN** transfer-service calls `POST /api/v1/transfers/execute` with `{"sourceAccountId", "targetAccountId", "amountMinor", "idempotencyKey"}`
- **THEN** the response status SHALL be `200 OK`
- **THEN** the source account `balanceMinor` SHALL decrease and target SHALL increase by the same `amountMinor` — both in the same transaction

#### Scenario: Insufficient funds on source returns 422
- **WHEN** the source account has insufficient balance
- **THEN** the response status SHALL be `422 Unprocessable Entity`
- **THEN** neither account balance SHALL change

#### Scenario: Duplicate call is idempotent
- **WHEN** transfer-service retries `POST /api/v1/transfers/execute` with the same `idempotencyKey`
- **THEN** the response status SHALL be `200 OK`
- **THEN** no additional balance mutation SHALL occur

### Requirement: Execute debit-only step for saga
The service SHALL expose `POST /api/v1/transfers/execute-debit` that debits the source account and records the debit under the provided `idempotencyKey`. Used by transfer-service as step 1 of the external transfer saga.

#### Scenario: Successful saga debit
- **WHEN** transfer-service calls `POST /api/v1/transfers/execute-debit` with valid payload
- **THEN** the response status SHALL be `200 OK`
- **THEN** the source `balanceMinor` SHALL decrease by `amountMinor`

#### Scenario: Insufficient funds returns 422
- **WHEN** source balance is insufficient
- **THEN** the response status SHALL be `422 Unprocessable Entity` and balance is unchanged

### Requirement: Compensate saga debit via credit
The service SHALL expose `POST /api/v1/transfers/execute-credit` that credits the source account back, reversing a prior saga debit. Used by transfer-service as the compensation step.

#### Scenario: Successful compensation
- **WHEN** transfer-service calls `POST /api/v1/transfers/execute-credit` with `idempotencyKey = transferId + "-compensate"`
- **THEN** the response status SHALL be `200 OK`
- **THEN** the source `balanceMinor` SHALL increase by `amountMinor`

#### Scenario: Duplicate compensation is idempotent
- **WHEN** transfer-service retries compensation with the same `idempotencyKey`
- **THEN** the response status SHALL be `200 OK` and balance is not credited twice
