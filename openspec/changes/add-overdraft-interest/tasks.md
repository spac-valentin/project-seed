## 0. Skeleton

- [ ] 0.1 Define `OverdraftInterestStrategy` outbound port in `port/`: `Money calculateInterest(AccountId accountId, Stream<LedgerEntry> entries, LocalDate periodStart, LocalDate periodEnd)` — interface only
- [ ] 0.2 Define `LedgerHistoryPort.stream(accountId, periodStart, periodEnd): Stream<LedgerEntry>` — interface only
- [ ] 0.3 `interestpost/` feature package: stub `PostOverdraftInterestService`, stub `OverdraftInterestJob` `@Scheduled(cron="0 5 0 1 * *", zone="UTC")` with empty body
- [ ] 0.4 Stub `FlatRateOverdraftInterestStrategy` implementing `OverdraftInterestStrategy`
- [ ] 0.5 Wire all beans in config

## A. Domain model

- [ ] A.1 Extend the sealed `AccountEvent` catalog with `account.interest_charged`
- [ ] A.2 Implement `FlatRateOverdraftInterestStrategy` configured via `account-service.overdraft.rate` (default `0.10`): process the entries stream day by day in UTC; on negative end-of-day balance accrue `|balance| * rate / 365`; sum across days; round half-up to currency minor units ONCE at the end
- [ ] A.3 Implementations MUST consume the `Stream` with try-with-resources
- [ ] A.4 Unit tests for `FlatRateOverdraftInterestStrategy`:
  - Single day overdrawn → expected accrual
  - Non-negative day contributes zero
  - Multi-day rounded once at the end, not per day
  - Rounding half-up at currency minor-units precision
  - Stream is closed even when the strategy throws (try-with-resources verified)

## B. Persistence & messaging

- [ ] B.1 Adapter for `LedgerHistoryPort` over the persistence tier (JDBC cursor or streaming JPA query)
- [ ] B.2 Integration test for streaming adapter — verifies cursor-based retrieval and stream closure

## C. Services

- [ ] C.1 Implement `PostOverdraftInterestService`:
  - For each account: open `LedgerHistoryPort.stream(accountId, periodStart, periodEnd)` (try-with-resources) and invoke the strategy
  - If returned amount > 0: open the per-account TX with `findByIdForUpdate` lock, insert `INTEREST` ledger row (type=`INTEREST`, negative `signedAmountMinor`, `actorId="system:overdraft-interest"`, `idempotencyKey="interest:<accountId>:<YYYY-MM>"`, `effective_overdraft_limit_minor` copied), update `account.balance_minor`, emit `account.interest_charged` — all in one TX
- [ ] C.2 Map duplicate-key violations on the interest idempotency key to a no-op success path with an `INFO` log (rerun safety)
- [ ] C.3 Implement `OverdraftInterestJob`: query all `OPEN`/`FROZEN` accounts with overdraft activity in the prior month (`SELECT account.id FROM account WHERE status IN ('OPEN','FROZEN') AND EXISTS (SELECT 1 FROM ledger_entry e WHERE e.account_id = account.id AND e.posted_at >= <periodStart> AND e.posted_at < <periodEnd> AND e.balance_after_minor < 0)`)
- [ ] C.4 Unit tests for `PostOverdraftInterestService` with mocked ports

## D. Controllers & DTOs

- [ ] D.1 Allow operators to manually trigger the job for a specific account + period via an actuator endpoint on the management port (per `add-account-scaffold` D5 management-port practice)
- [ ] D.2 `account.interest.posted.count` counter (tag: `currency`)
- [ ] D.3 Integration tests:
  - Monthly job posts exactly one `INTEREST` row per `(account, period)`
  - Job rerun for the same `(account, period)` is a no-op (mapped to success)
  - Account with no overdraft activity → skipped (strategy returns 0, no row inserted)
  - `FROZEN` accounts charged
  - `CLOSED` accounts skipped
  - Event payload carries `period`, `apr: 0.10`, `dayCount: "ACT/365"`
  - `INTEREST` insert allowed below `-overdraft_limit_minor` (CHECK carve-out from `add-credit-account`)
  - Manual trigger via management endpoint runs the same logic for a chosen account + period

## Build & verify

- [ ] V.1 `./gradlew :services:account-service:spotlessApply`
- [ ] V.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] V.3 `./gradlew :services:account-service:test`
- [ ] V.4 `scripts/lint.sh` clean
- [ ] V.5 `helm lint services/account-service/deploy/helm/account-service`

## OpenSpec finalization

- [ ] F.1 `openspec status --change "add-overdraft-interest"` reports all artifacts done
- [ ] F.2 After implementation and merge, run `/opsx:archive add-overdraft-interest`
