## ADDED Requirements

### Requirement: `OverdraftInterestStrategy` port

The system MUST define an outbound port `OverdraftInterestStrategy` in the `port/` package exposing a single method `Money calculateInterest(AccountId accountId, Stream<LedgerEntry> entries, LocalDate periodStart, LocalDate periodEnd)`. The `entries` Stream is a cursor over the ledger entries needed to compute the period's interest; implementations MUST consume it with try-with-resources (or equivalent) and MUST NOT collect it into an in-memory List unless the period is known to be small. The implementation MUST be wired as a bean in `config/` using `@Configuration` + `@Bean` per the project DI rules (no `@Component`/`@Service` scanning).

#### Scenario: Port exists and is wired

- **WHEN** the application context starts
- **THEN** exactly one bean of type `OverdraftInterestStrategy` is present and resolvable by the interest-posting service

#### Scenario: Strategy is swappable

- **WHEN** the bean wiring in `config/` is replaced by a different implementation
- **THEN** no feature-package code requires modification

### Requirement: `LedgerHistoryPort` for streaming reads

The system MUST define an outbound port `LedgerHistoryPort.stream(AccountId accountId, LocalDate periodStart, LocalDate periodEnd): Stream<LedgerEntry>` returning a closeable streaming cursor over ledger entries in the period. The implementation MUST NOT materialize the entire result set in memory.

#### Scenario: Stream is closeable

- **WHEN** the caller uses try-with-resources around the returned `Stream`
- **THEN** the underlying database cursor is closed when the try block exits, even on exception

### Requirement: Flat 10% APR implementation

The v1 implementation `FlatRateOverdraftInterestStrategy` MUST be constructed with a single configuration value `rate` (default `0.10`, i.e. 10% APR) and MUST compute interest using an act/365 day-count convention. For each day in `[periodStart, periodEnd]`, the strategy MUST compute the account's end-of-day balance by replaying the ledger up to that day's last `seqNo`. When the end-of-day balance is negative, the strategy MUST accrue `|balance| * rate / 365` for that day. The sum across days MUST be rounded half-up to the currency's minor-unit precision ONCE at the end, not per day.

#### Scenario: Single day overdrawn

- **WHEN** an account ended a single day at `-100.00 EUR` with `rate=0.10`
- **THEN** the strategy returns approximately `100.00 * 0.10 / 365` ≈ `0.0274` EUR, rounded half-up to `0.03 EUR`

#### Scenario: Day with non-negative balance contributes nothing

- **WHEN** an account ended a day at `0` or positive
- **THEN** that day contributes `0` interest

#### Scenario: Multiple days summed and rounded once

- **WHEN** the daily fractional accruals would sum to `1.2376 EUR` for the period
- **THEN** the strategy returns `1.24 EUR` (rounded half-up at the end, not per day)

### Requirement: Monthly posting on the 1st at 00:05 UTC

The system MUST run an `@Scheduled` job with cron expression `0 5 0 1 * *` and zone `UTC` that, for every account with any overdraft activity during the prior calendar month, invokes the `OverdraftInterestStrategy` for the period `[YYYY-MM-01, YYYY-MM-lastDay]` (UTC) and posts the returned amount as an `INTEREST` ledger entry with negative `signedAmountMinor`. The row's `type` discriminator MUST be `INTEREST` (NOT `DEBIT`); the sign on `signedAmountMinor` makes it debt-increasing. The CHECK constraint carve-out from `add-credit-account` admits insertions that push the balance below `-effectiveOverdraftLimitMinor`.

#### Scenario: Job fires monthly

- **WHEN** the job clock advances past `2026-07-01T00:05:00Z`
- **THEN** the interest job invokes the strategy for the period `[2026-06-01, 2026-06-30]` for each eligible account

#### Scenario: Account without overdraft activity skipped

- **WHEN** an account stayed non-negative for every day of the prior month
- **THEN** the strategy is invoked and returns `0`; the system MUST NOT insert an `INTEREST` row

### Requirement: Interest-entry idempotency

The system MUST set the `idempotencyKey` on each `INTEREST` ledger row to `"interest:<accountId>:<YYYY-MM>"` where the year and month identify the **period** being charged. This makes the monthly job safe to rerun: a second invocation MUST fail the `UNIQUE(account_id, idempotency_key)` constraint and the application MUST treat the conflict as success (no-op), logged at `INFO`.

#### Scenario: Job rerun is a no-op

- **WHEN** the monthly job runs twice for the same period for the same account
- **THEN** the ledger contains exactly one `INTEREST` row for that `(account, period)`; no error is surfaced upstream; the duplicate attempt is logged at `INFO`

### Requirement: `INTEREST` entry type and event

Every successful `INTEREST` insert MUST enqueue an `account.interest_charged` event in the outbox whose payload includes `seqNo` (the ledger row's per-account ledger-chain sequence), `entryId`, `period: {from, to}` (as `LocalDate`s), `amountMinor`, `currency`, `balanceAfterMinor`, `apr` (decimal fraction, e.g. `0.10` for 10% APR — NOT a percentage), and `dayCount` (string, e.g. `"ACT/365"`).

#### Scenario: Event emitted on interest posting

- **WHEN** an `INTEREST` row is inserted with `amountMinor=27` for period `2026-06`
- **THEN** an `account.interest_charged` event is enqueued containing the period bounds, `amount`, `apr: 0.10`, and `dayCount: "ACT/365"`

### Requirement: FROZEN accounts accrue and are charged

The system MUST include `FROZEN` accounts in the monthly interest job. Operational freeze does not pause debt accrual. The `FROZEN`-blocks-debits rule from `add-debit-account` applies only to user-initiated `DEBIT` operations, not to system-generated `INTEREST` entries.

#### Scenario: Frozen account charged

- **WHEN** an account spent the entire prior month in `FROZEN` with a negative balance
- **THEN** the job posts the corresponding `INTEREST` row

### Requirement: CLOSED accounts excluded

The system MUST exclude accounts in `CLOSED` status from the monthly interest job. Close requires `balance_minor == 0`, so no closed account can legitimately accrue overdraft interest after closure.

#### Scenario: Closed account skipped

- **WHEN** an account was `CLOSED` for the entire prior month
- **THEN** the strategy is not invoked for it and no `INTEREST` row is inserted

### Requirement: Time zone is UTC

The system MUST compute period boundaries in UTC. "End of day" for accrual purposes is the UTC end of the calendar day. The schedule's cron is interpreted in UTC.

#### Scenario: UTC boundary

- **WHEN** the operator's local time zone is `Europe/Bucharest`
- **THEN** the job still fires at `00:05 UTC` and the period boundaries are computed as UTC dates
