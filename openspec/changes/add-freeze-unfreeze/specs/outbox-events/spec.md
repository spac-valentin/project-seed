## MODIFIED Requirements

### Requirement: Event types catalog (seeded)

The system MUST emit, and the outbox MUST recognize, the event types in the catalog. This change extends the catalog with `account.frozen` and `account.unfrozen`. The current catalog is: `account.opened`, `account.frozen`, `account.unfrozen`. Subsequent changes extend the catalog further. Any other event type emitted by service code MUST be rejected at the application layer.

#### Scenario: account.frozen recognized

- **WHEN** the freeze endpoint emits `account.frozen`
- **THEN** the outbox accepts the row and the publisher delivers it

#### Scenario: account.unfrozen recognized

- **WHEN** the unfreeze endpoint emits `account.unfrozen`
- **THEN** the outbox accepts the row and the publisher delivers it

#### Scenario: Unknown event type still rejected

- **WHEN** application code attempts to enqueue an event whose `eventType` is `account.something_else`
- **THEN** the enqueue is rejected at compile time (sealed type) or runtime with a descriptive exception

## ADDED Requirements

### Requirement: `account.frozen` event payload

The `account.frozen` event payload MUST include `accountId`, `reason` (the freeze reason from the enum), `actorId` (from `X-Principal`), and `frozenAt` (`Instant`, UTC).

#### Scenario: Payload shape

- **WHEN** an `account.frozen` event is published
- **THEN** its `data` payload contains the four fields above with their correct types

### Requirement: `account.unfrozen` event payload

The `account.unfrozen` event payload MUST include `accountId`, `reason`, `actorId`, and `unfrozenAt` (`Instant`, UTC).

#### Scenario: Payload shape

- **WHEN** an `account.unfrozen` event is published
- **THEN** its `data` payload contains the four fields above with their correct types
