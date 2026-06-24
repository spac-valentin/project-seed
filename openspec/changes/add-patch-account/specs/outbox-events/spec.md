## MODIFIED Requirements

### Requirement: Event types catalog (seeded)

This change extends the catalog with `account.overdraft_limit_changed` and `account.display_name_changed`. The current catalog is: `account.opened`, `account.frozen`, `account.unfrozen`, `account.closed`, `account.overdraft_limit_changed`, `account.display_name_changed`. Subsequent changes extend the catalog further (`add-credit-account`, `add-debit-account`, `add-reverse-entry`, `add-overdraft-interest`).

#### Scenario: account.overdraft_limit_changed recognized

- **WHEN** the PATCH endpoint emits `account.overdraft_limit_changed`
- **THEN** the outbox accepts the row and the publisher delivers it

#### Scenario: account.display_name_changed recognized

- **WHEN** the PATCH endpoint emits `account.display_name_changed`
- **THEN** the outbox accepts the row and the publisher delivers it

## ADDED Requirements

### Requirement: `account.overdraft_limit_changed` event payload

The `account.overdraft_limit_changed` event payload MUST include `accountId`, `previousLimit` (long, the value before the PATCH), `newLimit` (long, the value after), `actorId` (from `X-Principal`), and `changedAt` (`Instant`, UTC).

#### Scenario: Payload shape

- **WHEN** an `account.overdraft_limit_changed` event is published
- **THEN** its `data` payload contains the five fields above with their correct types

### Requirement: `account.display_name_changed` event payload

The `account.display_name_changed` event payload MUST include `accountId`, `previousName` (string, nullable for forward-compat with future clear operations; in v1 always non-null since open requires a name or absence-as-null), `newName` (string, nullable for forward-compat; always non-empty in v1), `actorId`, and `changedAt` (`Instant`, UTC).

#### Scenario: Payload shape

- **WHEN** an `account.display_name_changed` event is published
- **THEN** its `data` payload contains the five fields above with their correct types
