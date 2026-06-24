## MODIFIED Requirements

### Requirement: Event types catalog (seeded)

This change extends the catalog with `account.debited`. The current catalog is: `account.opened`, `account.frozen`, `account.unfrozen`, `account.closed`, `account.overdraft_limit_changed`, `account.display_name_changed`, `account.credited`, `account.debited`.

#### Scenario: account.debited recognized

- **WHEN** the debit endpoint emits `account.debited`
- **THEN** the outbox accepts the row and the publisher delivers it

## ADDED Requirements

### Requirement: `account.debited` event payload

The `account.debited` event payload MUST include `accountId`, `entryId` (UUID of the ledger row), `seqNo` (long, the ledger-chain sequence), `amount` (Money, **non-negative magnitude** — the ledger row's `signedAmountMinor` carries the sign; consumers don't have to flip signs), `balanceAfterMinor` (long, may be negative if the debit used overdraft), `actorId` (from `X-Principal`), `postedAt` (`Instant`, UTC), and `reason` (string, nullable).

#### Scenario: Payload shape

- **WHEN** an `account.debited` event is published
- **THEN** its `data` payload contains the eight fields above; `amount` is positive (the magnitude); `balanceAfterMinor` may be negative
