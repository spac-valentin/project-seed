## MODIFIED Requirements

### Requirement: Event types catalog (seeded)

This change extends the catalog with `account.reversed`, `account.reversal_overdraft_breach`, `account.closed_with_residual`. The current catalog is: `account.opened`, `account.frozen`, `account.unfrozen`, `account.closed`, `account.overdraft_limit_changed`, `account.display_name_changed`, `account.credited`, `account.debited`, `account.reversed`, `account.reversal_overdraft_breach`, `account.closed_with_residual`.

#### Scenario: account.reversed recognized

- **WHEN** the reversal endpoint emits `account.reversed`
- **THEN** the outbox accepts the row and the publisher delivers it

#### Scenario: account.reversal_overdraft_breach recognized

- **WHEN** the reversal endpoint emits `account.reversal_overdraft_breach`
- **THEN** the outbox accepts the row and the publisher delivers it

#### Scenario: account.closed_with_residual recognized

- **WHEN** the reversal endpoint emits `account.closed_with_residual`
- **THEN** the outbox accepts the row and the publisher delivers it

## ADDED Requirements

### Requirement: `account.reversed` event payload

The `account.reversed` event payload MUST include `accountId`, `entryId` (UUID of the reversal row), `originalEntryId`, `signedAmountMinor` (signed; opposite of the original's), `balanceAfterMinor`, `actorId`, `postedAt`, and `reason`.

#### Scenario: Payload shape

- **WHEN** an `account.reversed` event is published
- **THEN** its `data` payload contains the eight fields above with their correct types

### Requirement: `account.reversal_overdraft_breach` event payload

The `account.reversal_overdraft_breach` event payload MUST include `accountId`, `entryId` (the reversal row that caused the breach), `originalEntryId`, `balanceAfterMinor` (negative; below `-overdraftLimitMinor`), `overdraftLimitMinor` (the limit that was breached), `actorId`, and `postedAt` (`Instant`, UTC). This event is a **warning event** indicating that an automatic correction pushed the balance past the configured overdraft tolerance; consumers SHOULD alert operations.

#### Scenario: Payload shape

- **WHEN** an `account.reversal_overdraft_breach` event is published
- **THEN** its `data` payload contains the seven fields above; `balanceAfterMinor < -overdraftLimitMinor`

### Requirement: `account.closed_with_residual` event payload

The `account.closed_with_residual` event payload MUST include `accountId`, `triggerEntryId` (the reversal row that caused the residual), `residualBalanceMinor` (non-zero), `currency`, `actorId`, and `triggeredAt` (`Instant`, UTC). This event signals an out-of-band operator workflow: settle the residual via refund / write-off / escheatment / recovery case (workflow itself is out of v1 scope per the deferred notes).

#### Scenario: Payload shape

- **WHEN** an `account.closed_with_residual` event is published
- **THEN** its `data` payload contains the six fields above; `residualBalanceMinor != 0`
