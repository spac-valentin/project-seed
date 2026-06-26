## ADDED Requirements

### Requirement: Ledger-level uniqueness backstop for money operations

The system MUST enforce a partial `UNIQUE (account_id, idempotency_key) WHERE idempotency_key IS NOT NULL` constraint on `ledger_entry`. Two ledger inserts for the same `(account_id, idempotency_key)` MUST fail at the database, providing a last-resort guarantee against duplicate ledger rows even if the idempotency-record check from `add-open-account` is bypassed by a future bug.

#### Scenario: Duplicate ledger insert attempt

- **WHEN** a faulty code path attempts to insert two `CREDIT` ledger rows with the same `(accountId, idempotencyKey)`
- **THEN** the second insert raises a unique-constraint violation; the application MUST map this to `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict`

#### Scenario: System-generated entries are exempt

- **WHEN** the future overdraft-interest job inserts an `INTEREST` row with a deterministic `idempotency_key` (e.g. `interest:<accountId>:<YYYY-MM>`)
- **THEN** the constraint allows a single row per `(account, period)`; a rerun of the job hits the constraint and is mapped to a no-op success path
