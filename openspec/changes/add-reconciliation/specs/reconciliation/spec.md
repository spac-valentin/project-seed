## ADDED Requirements

### Requirement: Nightly reconciliation schedule

The system MUST run an `@Scheduled` reconciliation job once per day. The default cron expression MUST be `0 0 2 * * *` in UTC (02:00 UTC nightly). The schedule MUST be configurable via application properties.

#### Scenario: Job runs at the configured time

- **WHEN** the wall clock advances past `02:00 UTC`
- **THEN** the reconciliation job executes exactly once for that day

#### Scenario: Manual trigger available for operators

- **WHEN** an operator invokes the reconciliation job via the actuator endpoint on the management port
- **THEN** the job runs ad hoc with the same logic as the scheduled run

#### Scenario: Manual trigger scoped to one account

- **WHEN** an operator invokes the actuator endpoint with `?accountId=<id>`
- **THEN** only that account is reconciled

### Requirement: Snapshot isolation

Each per-account check MUST run inside a transaction with isolation level `REPEATABLE READ` and access mode `READ ONLY`. This guarantees that the sum check and chain check observe the same snapshot, preventing false drift alerts caused by concurrent CREDIT/DEBIT/REVERSAL/INTEREST commits landing between the two queries. The job MUST NOT hold a single TX open for the whole run.

#### Scenario: Concurrent write does not corrupt the snapshot

- **WHEN** a credit commits between the per-account sum-check query and the chain-check query
- **THEN** the reconciliation TX observes the pre-commit snapshot for both queries; neither a false drift nor a false chain violation is reported for that account

### Requirement: Sum check per account

For each account the system MUST verify that `account.balanceMinor` equals `SUM(signed_amount_minor)` across all ledger entries for that account. On discrepancy the system MUST log at `WARN` with `accountId`, `expected` (sum), and `actual` (cached balance) AND increment a `reconciliation.drift.count` counter.

#### Scenario: Healthy account passes

- **WHEN** an account's cached balance equals the ledger sum
- **THEN** no log, no metric increment

#### Scenario: Drift detected

- **WHEN** an account's cached balance differs from the ledger sum by any non-zero amount
- **THEN** a `WARN` log is emitted with the discrepancy and `reconciliation.drift.count` increments; the account row is NOT modified

### Requirement: Ledger chain check

For each account the system MUST stream ledger entries in `seqNo` order and assert that `balance_after_minor[n] = balance_after_minor[n-1] + signed_amount_minor[n]`, with `balance_after_minor[0]` treated as `signed_amount_minor[1]` (i.e., the first entry's `balance_after_minor` equals its `signed_amount_minor` when the implied opening is `0`). Chain violations MUST be logged at `WARN` and counted on `reconciliation.chain.violations.count`.

#### Scenario: Continuous chain passes

- **WHEN** for every consecutive pair of entries the chain identity holds
- **THEN** no log, no counter increment

#### Scenario: Broken chain detected

- **WHEN** `balance_after_minor[n] != balance_after_minor[n-1] + signed_amount_minor[n]` for some `n`
- **THEN** a `WARN` log records `accountId`, `seqNo`, `expected`, and `actual`, and the chain-violation counter increases

### Requirement: Never auto-correct

The reconciliation job MUST be strictly read-only. It MUST NOT execute any `INSERT`, `UPDATE`, or `DELETE` against `account`, `ledger_entry`, `outbox`, or `idempotency_record`. Detected drift requires human investigation because it indicates either a code bug, an unauthorized write, or storage corruption — all of which MUST NOT be hidden.

#### Scenario: No writes from the job

- **WHEN** the reconciliation job runs
- **THEN** the transaction is opened as read-only and any write attempt fails (e.g., `org.springframework.dao.TransientDataAccessResourceException`); the job logs the failure and exits without modifying data

### Requirement: Run duration and outcome metrics

The system MUST record the duration of each reconciliation run and the outcome (`OK`, `DRIFT_DETECTED`, `FAILED`) via a `reconciliation.run.duration` timer with an `outcome` tag. The system MUST also set `account.balance.drift.gauge` at the end of each run to the count of accounts observed with drift (gauges are SET, not incremented).

#### Scenario: Healthy run

- **WHEN** the job completes successfully with no drift
- **THEN** the timer records the duration with `outcome=OK`; the gauge is set to `0`

#### Scenario: Drift run

- **WHEN** the job completes successfully but detects drift on `N` accounts
- **THEN** the timer records the duration with `outcome=DRIFT_DETECTED`; the gauge is set to `N`

#### Scenario: Failed run

- **WHEN** the job throws an unhandled exception
- **THEN** the timer records the duration with `outcome=FAILED` and the exception is logged at `ERROR`
