## Why

Accounts in overdraft accrue interest. The product decision for v1 is a flat 10% APR with act/365 daily accrual posted monthly, but the rate model has to be swappable — different jurisdictions, customer segments, and promotional rates will follow. This change introduces an `OverdraftInterestStrategy` outbound port with a v1 flat-rate implementation, and the monthly `@Scheduled` job that posts INTEREST ledger entries for accounts with overdraft activity in the prior month.

## What Changes

- `OverdraftInterestStrategy` outbound port in `port/` exposing `Money calculateInterest(AccountId, Stream<LedgerEntry>, LocalDate periodStart, LocalDate periodEnd)`. Stream-based so long histories don't blow heap on every monthly run; implementations close the stream via try-with-resources.
- `LedgerHistoryPort.stream(accountId, periodStart, periodEnd)` returns a closeable `Stream<LedgerEntry>` over the period — added in this change to back the strategy.
- v1 implementation `FlatRateOverdraftInterestStrategy(rate = 0.10)`, act/365 day-count: for each day in the period, replay the ledger up to that day's last `seqNo` to get end-of-day balance; if negative, accrue `|balance| * rate / 365`. Sum across days. Round half-up to currency minor units once at the end.
- Monthly `@Scheduled(cron = "0 5 0 1 * *", zone = "UTC")` — fires the 1st of each month at 00:05 UTC.
- For each account with overdraft activity in the prior month: post a system-generated `INTEREST` ledger entry (type discriminator `INTEREST`, negative `signedAmountMinor` — not a `DEBIT` row) with `actor_id = "system:overdraft-interest"` and `idempotency_key = "interest:<accountId>:<YYYY-MM>"`. The CHECK constraint carve-out from [add-ledger](../add-ledger/) admits the insert even when it would push past `-overdraft_limit_minor` (compounding overdraft is the point).
- `account.interest_charged` event emitted via the outbox contract from [add-outbox-events](../add-outbox-events/), payload carrying `seqNo`, `entryId`, `period`, `amountMinor`, `currency`, `balanceAfterMinor`, `apr` (decimal fraction, e.g. `0.10`, NOT `ratePct`), `dayCount: "ACT/365"`.
- FROZEN accounts accrue and are charged (debt does not pause on operational freeze). CLOSED accounts are excluded (close requires balance ≥ 0).
- Monthly job rerun is a no-op: the duplicate `idempotency_key` violates the ledger's `UNIQUE (account_id, idempotency_key)` constraint and is mapped to success.

## Capabilities

### New Capabilities

- `overdraft-interest`: strategy port + flat-rate (10% APR) implementation, act/365 daily accrual model, monthly posting job (1st at 00:05 UTC), interest-entry idempotency key format `interest:<accountId>:<YYYY-MM>`, `INTEREST` ledger entry type usage, FROZEN-accrues / CLOSED-excluded semantics.

## Impact

- **New feature package** under `services/account-service/interestpost/`.
- **Depends on** [add-ledger](../add-ledger/) (INTEREST type, CHECK carve-out, ledger insert path) and [add-outbox-events](../add-outbox-events/) (event emission).
- **New ports**: `OverdraftInterestStrategy`, `LedgerHistoryPort`.
- **New Micrometer metric**: `account.interest.posted.count` (counter, tag `currency`).
- **No new Flyway migrations** — the `INTEREST` type discriminator is already in the `ledger_entry.type` enum from [add-ledger](../add-ledger/).
- **No new REST endpoints** — interest posting is system-initiated only.
- **New Pub/Sub event type** `account.interest_charged` plugged into the outbox catalog.
