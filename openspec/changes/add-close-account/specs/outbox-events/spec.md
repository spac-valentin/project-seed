## MODIFIED Requirements

### Requirement: Event types catalog (seeded)

This change extends the catalog with `account.closed`. The current catalog is: `account.opened`, `account.frozen`, `account.unfrozen`, `account.closed`. Subsequent changes extend the catalog further.

#### Scenario: account.closed recognized

- **WHEN** the close endpoint emits `account.closed`
- **THEN** the outbox accepts the row and the publisher delivers it

## ADDED Requirements

### Requirement: `account.closed` event payload

The `account.closed` event payload MUST include `accountId`, `closedAt` (`Instant`, UTC), `actorId` (from `X-Principal`), and `previousStatus` (one of `OPEN`, `FROZEN`).

#### Scenario: Payload shape

- **WHEN** an `account.closed` event is published
- **THEN** its `data` payload contains the four fields above with their correct types
