## MODIFIED Requirements

### Requirement: Event types catalog (seeded)

This change extends the catalog with `account.interest_charged`. The current catalog is: `account.opened`, `account.frozen`, `account.unfrozen`, `account.closed`, `account.overdraft_limit_changed`, `account.display_name_changed`, `account.credited`, `account.debited`, `account.reversed`, `account.reversal_overdraft_breach`, `account.closed_with_residual`, `account.interest_charged`.

This completes the v1 event catalog. Future capability changes may extend it further.

#### Scenario: account.interest_charged recognized

- **WHEN** the interest-posting job emits `account.interest_charged`
- **THEN** the outbox accepts the row and the publisher delivers it

## ADDED Requirements

### Requirement: `account.interest_charged` event payload

The `account.interest_charged` event payload MUST include `accountId`, `entryId` (UUID of the ledger row), `seqNo` (long, the ledger-chain sequence for the row), `period: {from, to}` (LocalDates, inclusive `from` and exclusive `to`, both UTC), `amountMinor` (long, the magnitude in minor units), `currency` (ISO-4217), `balanceAfterMinor` (long, may be more negative than before — interest can compound overdraft), `apr` (decimal fraction, e.g. `0.10` for 10% APR — the `ratePct` field name is deliberately NOT used as it is ambiguous), and `dayCount` (string, e.g. `"ACT/365"`).

#### Scenario: Payload shape

- **WHEN** an `account.interest_charged` event is published
- **THEN** its `data` payload contains the nine fields above with their correct types; `apr` is a decimal fraction not a percentage; `period.from` is inclusive, `period.to` is exclusive
