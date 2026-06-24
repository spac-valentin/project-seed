## MODIFIED Requirements

### Requirement: Event types catalog (seeded)

This change extends the catalog with `account.credited`. The current catalog is: `account.opened`, `account.frozen`, `account.unfrozen`, `account.closed`, `account.overdraft_limit_changed`, `account.display_name_changed`, `account.credited`.

#### Scenario: account.credited recognized

- **WHEN** the credit endpoint emits `account.credited`
- **THEN** the outbox accepts the row and the publisher delivers it

## ADDED Requirements

### Requirement: `account.credited` event payload

The `account.credited` event payload MUST include `accountId`, `entryId` (UUID of the ledger row), `seqNo` (long, the ledger-chain sequence for the row — distinct from the envelope's `aggregateSeqNo`), `amount` (Money: `{"amount":"<value>","currency":"<ISO>"}`), `balanceAfterMinor` (long), `actorId` (from `X-Principal`), `postedAt` (`Instant`, UTC), and `reason` (string, nullable).

#### Scenario: Payload shape

- **WHEN** an `account.credited` event is published
- **THEN** its `data` payload contains the eight fields above with their correct types

#### Scenario: Envelope aggregateSeqNo distinct from payload seqNo

- **WHEN** an account that already received `account.opened` is credited
- **THEN** the envelope `aggregateSeqNo = 2` and the payload `seqNo = 1` (this is the first ledger entry for the account); consumers can use either depending on whether they care about per-account event order or per-account ledger-chain order
