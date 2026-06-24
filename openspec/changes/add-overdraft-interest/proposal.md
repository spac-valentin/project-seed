## Why

Customers who go into overdraft pay interest — that's the bank's compensation for short-term unsecured credit. v1 ships a flat 10% APR with act/365 daily accrual, posted monthly. The rate model needs to be swappable (rates change with policy, segments, and jurisdictions), so the computation lives behind an outbound port. This change introduces the `OverdraftInterestStrategy` port, the v1 flat-rate impl, and the monthly `@Scheduled` job that posts `INTEREST` ledger entries. Customers can finally be charged interest on their overdrafts.

## What Changes

- New outbound port `OverdraftInterestStrategy` with method `Money calculateInterest(AccountId accountId, Stream<LedgerEntry> entries, LocalDate periodStart, LocalDate periodEnd)`. Stream-based so long histories don't blow heap on monthly runs; implementations consume the stream with try-with-resources.
- New port `LedgerHistoryPort.stream(accountId, periodStart, periodEnd): Stream<LedgerEntry>` returning a closeable cursor — backs the strategy.
- v1 implementation `FlatRateOverdraftInterestStrategy(rate = 0.10)` configured via `account-service.overdraft.rate`. Act/365 day-count: for each day in the period, replay the entries stream up to that day's last `seqNo` to get end-of-day balance; if negative, accrue `|balance| * rate / 365`. Sum across days, round half-up to currency minor units **once at the end**.
- Monthly `@Scheduled(cron = "0 5 0 1 * *", zone = "UTC")` — 1st of each month at 00:05 UTC.
- For each `OPEN` or `FROZEN` account with overdraft activity in the prior month (SQL `EXISTS` over ledger), the job invokes the strategy. If the returned amount > 0, it posts an `INTEREST` ledger entry (type discriminator `INTEREST`, NOT `DEBIT`; negative `signedAmountMinor` makes it debt-increasing) with `actor_id="system:overdraft-interest"` and `idempotency_key="interest:<accountId>:<YYYY-MM>"`. The CHECK constraint carve-out from [add-credit-account](../add-credit-account/) D3 admits the insert even when it pushes past `-overdraft_limit_minor`.
- The same TX emits `account.interest_charged` event carrying `apr: 0.10` (decimal fraction, NOT `ratePct`), `dayCount: "ACT/365"`.
- FROZEN accounts accrue and are charged (the `FROZEN`-blocks-debits rule from [add-debit-account](../add-debit-account/) applies only to user-initiated DEBIT operations). CLOSED accounts are excluded.
- Monthly job rerun is a no-op: the duplicate `idempotency_key` violates the ledger's `UNIQUE (account_id, idempotency_key)` constraint and is mapped to success.

## Capabilities

### New Capabilities

- `overdraft-interest`: strategy port + flat-rate impl, monthly posting job, INTEREST entry idempotency key format, FROZEN-accrues / CLOSED-excluded semantics, act/365 day-count convention.

### Modified Capabilities

- `outbox-events`: extends catalog with `account.interest_charged`.

## Impact

- **Depends on** [add-credit-account](../add-credit-account/) (ledger schema, INTEREST type in enum, CHECK carve-out, UNIQUE backstop), [add-debit-account](../add-debit-account/) (debit semantics that interest references).
- **No new Flyway migration** — the `INTEREST` type is already in the enum.
- **No new libs**.
- **No Helm chart changes** beyond a configuration entry in values for `account-service.overdraft.rate`.
- **New feature package**: `interestpost/`.
- **New Micrometer metric**: `account.interest.posted.count` (counter, tag `currency`).
