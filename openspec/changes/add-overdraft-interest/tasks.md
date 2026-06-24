> This change introduces the overdraft-interest strategy port, the v1 flat-rate implementation, and the monthly `@Scheduled` posting job. Depends on `add-ledger` (INTEREST type + CHECK carve-out) and `add-outbox-events` (`account.interest_charged` event).

## 1. Ports

- [ ] 1.1 Define `OverdraftInterestStrategy` outbound port in `port/`: `Money calculateInterest(AccountId accountId, Stream<LedgerEntry> entries, LocalDate periodStart, LocalDate periodEnd)`. Implementations MUST consume the `Stream` with try-with-resources
- [ ] 1.2 Define `LedgerHistoryPort.stream(accountId, periodStart, periodEnd)` returning a closeable `Stream<LedgerEntry>` for the period — backs the strategy
- [ ] 1.3 Adapter for `LedgerHistoryPort` over the persistence tier (JDBC cursor or streaming JPA query)

## 2. v1 strategy

- [ ] 2.1 `FlatRateOverdraftInterestStrategy` implementation; configured via `account-service.overdraft.rate` (default `0.10`)
- [ ] 2.2 Process the entries stream day by day to compute end-of-day balance; on negative days accrue `|balance| * rate / 365`; sum across days; round half-up to currency minor units ONCE at the end
- [ ] 2.3 Bean wiring in `config/AccountServiceConfig.java`

## 3. Posting job

- [ ] 3.1 `interestpost/` feature package: `PostOverdraftInterestService`, `OverdraftInterestJob` `@Scheduled(cron="0 5 0 1 * *", zone="UTC")`
  - Queries all `OPEN`/`FROZEN` accounts with overdraft activity in the prior month (SQL `EXISTS` over ledger)
  - For each, opens the streaming `LedgerHistoryPort` for the period (try-with-resources) and invokes the strategy
  - If returned amount > 0, posts an `INTEREST` ledger row — type discriminator `INTEREST`, NOT `DEBIT`; negative `signedAmountMinor` — with `actorId="system:overdraft-interest"` and `idempotencyKey="interest:<accountId>:<YYYY-MM>"`. CHECK carve-out from `add-ledger` admits the insert even when it pushes past `-overdraft_limit_minor`
  - Emits `account.interest_charged` in the same TX with payload carrying `seqNo` (the ledger row's per-account seqNo), `entryId`, `period: {from, to}` (`LocalDate`s), `amountMinor`, `currency`, `balanceAfterMinor`, `apr: 0.10` (decimal fraction, NOT `ratePct`), `dayCount: "ACT/365"`

## 4. Rerun safety

- [ ] 4.1 Map duplicate-key violations on the interest idempotency key to a no-op success path with an `INFO` log (rerun safety guaranteed by the `UNIQUE(account_id, idempotency_key)` constraint from `add-ledger`)

## 5. Metrics

- [ ] 5.1 `account.interest.posted.count` counter (tag: `currency`)

## 6. Tests

- [ ] 6.1 Unit tests for `FlatRateOverdraftInterestStrategy`:
  - Single day overdrawn — verify accrual
  - Non-negative day contributes zero
  - Multi-day rounded once at the end (not per day)
  - Rounding half-up at currency minor-units precision
  - Stream is closed even when the strategy throws
- [ ] 6.2 Integration tests:
  - Monthly job posts a single `INTEREST` row per (account, period)
  - Job rerun for the same (account, period) is a no-op
  - Account with no overdraft activity in the prior month → skipped
  - `FROZEN` accounts charged (the FROZEN-blocks-debits rule from `add-account-management` applies only to user-initiated `DEBIT` operations, not system `INTEREST` rows)
  - `CLOSED` accounts skipped
  - Event payload carries `period`, `apr: 0.10`, `dayCount: "ACT/365"`
  - `INTEREST` insert allowed below `-overdraft_limit_minor` (compounding overdraft)

## 7. Build & verify

- [ ] 7.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 7.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 7.3 `./gradlew :services:account-service:test`
- [ ] 7.4 `./gradlew :services:account-service:buildHealth` clean
- [ ] 7.5 `scripts/lint.sh` clean
- [ ] 7.6 `helm lint services/account-service/deploy/helm/account-service` still passes

## 8. OpenSpec finalization

- [ ] 8.1 `openspec status --change "add-overdraft-interest"` reports all artifacts done
- [ ] 8.2 After implementation and merge, run `/opsx:archive add-overdraft-interest`
