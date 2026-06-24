## 1. Ports

- [ ] 1.1 Define `OverdraftInterestStrategy` outbound port in `port/`: `Money calculateInterest(AccountId accountId, Stream<LedgerEntry> entries, LocalDate periodStart, LocalDate periodEnd)`. Implementations MUST consume the `Stream` with try-with-resources
- [ ] 1.2 Define `LedgerHistoryPort.stream(accountId, periodStart, periodEnd): Stream<LedgerEntry>` — closeable cursor over the period
- [ ] 1.3 Adapter for `LedgerHistoryPort` over the persistence tier (JDBC cursor or streaming JPA query)

## 2. v1 strategy

- [ ] 2.1 `FlatRateOverdraftInterestStrategy` implementation configured via `account-service.overdraft.rate` (default `0.10`)
- [ ] 2.2 Process the entries stream day by day in UTC; on negative end-of-day balance accrue `|balance| * rate / 365`; sum across days; round half-up to currency minor units ONCE at the end
- [ ] 2.3 Bean wiring in `config/AccountServiceConfig.java`
- [ ] 2.4 Extend the sealed `AccountEvent` catalog with `account.interest_charged`

## 3. Monthly posting job

- [ ] 3.1 `interestpost/` feature package: `PostOverdraftInterestService`, `OverdraftInterestJob` `@Scheduled(cron="0 5 0 1 * *", zone="UTC")`
- [ ] 3.2 Job flow per run:
  - Query all `OPEN`/`FROZEN` accounts with overdraft activity in the prior month (`SELECT account.id FROM account WHERE status IN ('OPEN','FROZEN') AND EXISTS (SELECT 1 FROM ledger_entry e WHERE e.account_id = account.id AND e.posted_at >= <periodStart> AND e.posted_at < <periodEnd> AND e.balance_after_minor < 0)`)
  - For each, open `LedgerHistoryPort.stream(accountId, periodStart, periodEnd)` (try-with-resources) and invoke the strategy
  - If returned amount > 0: open the per-account TX with `findByIdForUpdate` lock, insert `INTEREST` ledger row (type=`INTEREST`, negative `signedAmountMinor`, `actorId="system:overdraft-interest"`, `idempotencyKey="interest:<accountId>:<YYYY-MM>"`, `effective_overdraft_limit_minor` copied), update `account.balance_minor`, emit `account.interest_charged` — all in one TX
- [ ] 3.3 Map duplicate-key violations on the interest idempotency key to a no-op success path with an `INFO` log (rerun safety)
- [ ] 3.4 `account.interest.posted.count` counter (tag: `currency`)
- [ ] 3.5 Allow operators to manually trigger the job for a specific account + period via an actuator endpoint on the management port (per `add-account-scaffold` D5 management-port practice)

## 4. Tests

- [ ] 4.1 Unit tests for `FlatRateOverdraftInterestStrategy`:
  - Single day overdrawn → expected accrual
  - Non-negative day contributes zero
  - Multi-day rounded once at the end, not per day
  - Rounding half-up at currency minor-units precision
  - Stream is closed even when the strategy throws (try-with-resources verified)
- [ ] 4.2 Integration tests:
  - Monthly job posts exactly one `INTEREST` row per `(account, period)`
  - Job rerun for the same `(account, period)` is a no-op (mapped to success)
  - Account with no overdraft activity → skipped (strategy returns 0, no row inserted)
  - `FROZEN` accounts charged
  - `CLOSED` accounts skipped
  - Event payload carries `period`, `apr: 0.10`, `dayCount: "ACT/365"`
  - `INTEREST` insert allowed below `-overdraft_limit_minor` (CHECK carve-out from `add-credit-account`)
  - Manual trigger via management endpoint runs the same logic for a chosen account + period

## 5. Build & verify

- [ ] 5.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 5.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 5.3 `./gradlew :services:account-service:test`
- [ ] 5.4 `scripts/lint.sh` clean
- [ ] 5.5 `helm lint services/account-service/deploy/helm/account-service`

## 6. OpenSpec finalization

- [ ] 6.1 `openspec status --change "add-overdraft-interest"` reports all artifacts done
- [ ] 6.2 After implementation and merge, run `/opsx:archive add-overdraft-interest`
