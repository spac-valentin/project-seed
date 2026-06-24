## Context

Accounts in overdraft accrue interest. v1 ships a flat 10% APR with act/365 daily accrual, posted monthly via a system-generated `INTEREST` ledger entry. The rate model must be swappable — jurisdictions, customer segments, and promotional rates will follow — so the interest computation lives behind an outbound port (`OverdraftInterestStrategy`). The strategy is stream-based so long account histories don't blow heap on monthly runs.

This change depends on [add-ledger](../add-ledger/) (the `INTEREST` ledger entry type, the CHECK-constraint carve-out for INTEREST rows, and the ledger insert path) and on [add-outbox-events](../add-outbox-events/) (the `account.interest_charged` event).

## Goals / Non-Goals

**Goals**

- Auditable, idempotent monthly interest posting.
- Swappable rate model behind a port.
- Bounded memory: no full-history materialization on every run.
- Re-run safety: idempotency-keyed by `(account, period)` so retries are no-ops.
- Honest day-count: act/365, end-of-day balance per day.

**Non-Goals**

- Variable rate (BCE / FED / BNR reference) — deferred.
- Tiered rate by customer segment — deferred.
- Promotional rates with start/end dates — deferred.
- Per-account rate override via PATCH — deferred.
- Different day-count conventions per jurisdiction (act/360, 30/360) — deferred.

## Decisions

### D1. Port — `OverdraftInterestStrategy`

`Money calculateInterest(AccountId accountId, Stream<LedgerEntry> entries, LocalDate periodStart, LocalDate periodEnd)`. Implementations MUST consume the `Stream` with try-with-resources and MUST NOT collect it into an in-memory `List` unless the period is bounded and small.

A companion port `LedgerHistoryPort.stream(accountId, periodStart, periodEnd)` returns a closeable `Stream<LedgerEntry>` over the period — the source the strategy reads from.

**Alternatives considered.** (a) `List<LedgerEntry>` parameter — rejected: forces full-history materialization on every monthly run; for long-lived accounts that's potentially millions of rows. (b) Pass a `LedgerHistoryPort` directly to the strategy — rejected as needlessly chatty; the strategy only needs to iterate, not query.

### D2. v1 implementation — `FlatRateOverdraftInterestStrategy`

Configured via `account-service.overdraft.rate` (default `0.10`). Act/365 day-count: for each day in `[periodStart, periodEnd]`, replay the entries stream up to that day's last `seqNo` to compute end-of-day balance. If negative, accrue `|balance| * rate / 365` for that day. Sum across days. Round half-up to the currency's minor-unit precision **once at the end**, not per day.

**Alternatives considered.** (a) End-of-period snapshot rather than daily accrual — rejected: penalizes customers who briefly dipped negative and misrepresents the integral. (b) Round per day — rejected: rounding error compounds across 28-31 days.

### D3. Monthly posting — `@Scheduled(cron = "0 5 0 1 * *", zone = "UTC")`

Fires the 1st of each month at 00:05 UTC. The job queries all `OPEN`/`FROZEN` accounts with any overdraft activity in the prior month (SQL `EXISTS` over ledger), opens the streaming `LedgerHistoryPort` for the period, and invokes the strategy. If the returned amount is positive, posts an `INTEREST` ledger entry with negative `signedAmountMinor`.

### D4. Interest entry shape

- Type discriminator: `INTEREST` (NOT `DEBIT`; the sign on `signedAmountMinor` makes it debt-increasing).
- `actor_id = "system:overdraft-interest"`.
- `idempotency_key = "interest:<accountId>:<YYYY-MM>"` where the year-month identifies the period being charged (i.e., the month that just ended).
- Bypasses the CHECK constraint per [add-ledger](../add-ledger/) D3 — interest may legitimately push the balance further below `-overdraft_limit_minor` (compounding overdraft is the point).

### D5. Re-run safety

Duplicate-key violations on the interest idempotency key are mapped to a no-op success path with an `INFO` log. The monthly job is therefore safe to rerun: a second invocation for the same `(account, period)` finds the row already present and exits cleanly.

### D6. FROZEN accrues, CLOSED excluded

- `FROZEN` accounts accrue and are charged. Operational freeze does not pause debt accrual. The `FROZEN`-blocks-debits rule from [add-account-management](../add-account-management/) D5 applies only to user-initiated `DEBIT` operations, not to system-generated `INTEREST` entries.
- `CLOSED` accounts are excluded. Close requires `balance_minor == 0`, so no closed account can legitimately accrue overdraft interest after closure.

### D7. Event emission

`account.interest_charged` event plugs into the outbox contract from [add-outbox-events](../add-outbox-events/). Payload: `seqNo` (the ledger row's per-account ledger-chain sequence), `entryId`, `period: {from, to}` (`LocalDate`s), `amountMinor`, `currency`, `balanceAfterMinor`, `apr` (decimal fraction, e.g. `0.10` for 10% APR — NOT a percentage; the field name `ratePct` was deliberately rejected as ambiguous), `dayCount: "ACT/365"`.

### D8. Time zone — UTC

Period boundaries computed in UTC. "End of day" for accrual is the UTC end of the calendar day. Cron is interpreted in UTC.

## Risks / Trade-offs

- **Stream replay is per-day**: for a 31-day period the strategy iterates ~once per day. Over a long-lived account that's O(31n) entries per monthly run. *Mitigation*: the stream is closeable and not materialized; if cost becomes meaningful, a checkpoint mechanism (last end-of-day balance per day stored monthly) can be added without breaking the port.
- **Flat rate baked into one bean** is operationally fragile if rates change frequently. *Mitigation*: the `OverdraftInterestStrategy` port allows zero-downtime swap to a config-driven or data-driven impl — see [notes/account-service-deferred.md §4](../../notes/account-service-deferred.md).

## Migration Plan

No new tables. The `INTEREST` discriminator is already part of `ledger_entry.type` from [add-ledger](../add-ledger/) D4.

## Open Questions

- **Rate-change rollouts** when the strategy moves beyond flat: do we apply the new rate from the first of the next month (clean cutoff) or pro-rata within a month (more accurate, more complex)? Deferred until the second strategy lands.
