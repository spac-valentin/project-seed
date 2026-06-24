## Context

Overdraft interest is the bank's compensation for short-term unsecured credit. The product decision: flat 10% APR with act/365 daily accrual posted monthly. The rate model is wrapped behind a port because flat rate is v1 only; jurisdictions, segments, and promotional rates land later.

The strategy is stream-based: for long-lived accounts the period's ledger may be many thousands of entries; materializing the whole list into a `List` parameter would blow heap on every monthly run.

## Goals / Non-Goals

**Goals**
- Auditable, idempotent monthly interest posting.
- Swappable rate model behind a port.
- Bounded memory: no full-history materialization.
- Re-run safety: idempotency-keyed by `(account, period)` so retries are no-ops.
- Honest day-count: act/365, end-of-day balance per day.

**Non-Goals**
- Variable rates (BCE / FED / BNR reference) — deferred.
- Tiered rates by customer segment — deferred.
- Promotional rates with start/end dates — deferred.
- Per-account rate override via PATCH — deferred.
- Different day-count conventions per jurisdiction (act/360, 30/360) — deferred.

## Decisions

### D1. Port — `OverdraftInterestStrategy`

`Money calculateInterest(AccountId accountId, Stream<LedgerEntry> entries, LocalDate periodStart, LocalDate periodEnd)`.

Implementations MUST consume the `Stream` with try-with-resources and MUST NOT collect it into an in-memory `List` unless the period is bounded and small.

A companion port `LedgerHistoryPort.stream(accountId, periodStart, periodEnd): Stream<LedgerEntry>` returns the closeable stream — the source the strategy reads from.

**Alternatives considered.** (a) `List<LedgerEntry>` parameter — rejected: forces full-history materialization. (b) Pass a `LedgerHistoryPort` directly to the strategy — rejected as needlessly chatty; the strategy only iterates, not queries.

### D2. v1 implementation — `FlatRateOverdraftInterestStrategy`

Configured via `account-service.overdraft.rate` (default `0.10`). Act/365 day-count: for each day in `[periodStart, periodEnd]`, replay entries up to that day's last `seqNo` to compute end-of-day balance. If negative, accrue `|balance| * rate / 365` for that day. Sum across days. Round half-up to currency minor units **once at the end**, not per day.

**Alternatives considered.** (a) End-of-period snapshot rather than daily accrual — rejected: penalizes customers who briefly dipped negative and misrepresents the integral. (b) Round per day — rejected: rounding error compounds across 28-31 days.

### D3. Schedule — `@Scheduled(cron = "0 5 0 1 * *", zone = "UTC")`

1st of each month at 00:05 UTC. The 5-minute offset gives downstream systems a moment to settle midnight rollover events. Cron interpreted in UTC; period boundaries computed in UTC.

### D4. Interest entry shape

- Type discriminator: `INTEREST` (NOT `DEBIT`; the sign on `signedAmountMinor` makes it debt-increasing).
- `actor_id = "system:overdraft-interest"` — a recognizable system identifier.
- `idempotency_key = "interest:<accountId>:<YYYY-MM>"` where `YYYY-MM` identifies the period being charged (the month that just ended).
- Bypasses the CHECK constraint per [add-credit-account](../add-credit-account/) D3: interest may legitimately push the balance further below `-overdraft_limit_minor`.

### D5. Re-run safety

Duplicate-key violations on the interest idempotency key are mapped to a no-op success path with an `INFO` log. The monthly job is therefore safe to rerun (e.g., after an operator manually triggers it for an account that was already charged).

### D6. FROZEN accrues, CLOSED excluded

- `FROZEN`: charged. The `FROZEN`-blocks-debits rule from [add-debit-account](../add-debit-account/) applies only to user-initiated `DEBIT` requests, not to system-generated `INTEREST` rows. Operational freeze does not pause debt accrual.
- `CLOSED`: skipped. Close requires `balance_minor == 0`, so no closed account can legitimately accrue overdraft interest after closure.

### D7. Event emission

`account.interest_charged` payload: `accountId`, `entryId`, `seqNo` (ledger-chain), `period: {from, to}` (`LocalDate`s, inclusive-exclusive UTC), `amountMinor`, `currency`, `balanceAfterMinor`, `apr` (decimal fraction, e.g. `0.10` — NOT `ratePct`; the `ratePct` name was rejected as ambiguous), `dayCount: "ACT/365"`.

### D8. Time zone — UTC

Period boundaries in UTC. "End of day" is the UTC end of the calendar day. Cron in UTC.

## Risks / Trade-offs

- **Stream replay is per-day**: for a 31-day period the strategy iterates ~once per day. Over a long-lived account that's O(31n) entries per monthly run. *Mitigation*: the stream is closeable and not materialized; if cost becomes meaningful, a checkpoint mechanism (last end-of-day balance per day stored monthly) can be added without breaking the port.
- **Flat rate baked into one bean** is operationally fragile if rates change frequently. *Mitigation*: the strategy port allows zero-downtime swap to a config-driven or data-driven impl.

## Migration Plan

No new tables. The `INTEREST` discriminator already exists in `ledger_entry.type` from [add-credit-account](../add-credit-account/) D4.
