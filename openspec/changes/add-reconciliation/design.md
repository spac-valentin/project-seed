## Context

The ledger from [add-ledger](../add-ledger/) is the source of truth; the cached `account.balance_minor` from [add-account-management](../add-account-management/) is a maintained projection. Bugs, manual DB tinkering, or storage faults could let them silently drift. Banking-grade auditability requires a nightly read-only job that proves `sum(ledger) == balance_minor` per account AND that the ledger chain is unbroken. Drift means a real problem; auto-correction would hide it.

## Goals / Non-Goals

**Goals**

- Per-account proof that the ledger and the cached balance agree.
- Per-account proof that the ledger chain (`balance_after[n] = balance_after[n-1] + signed[n]`) is unbroken.
- Snapshot consistency between the two checks (no false alerts from concurrent commits).
- Strict read-only enforcement — the job cannot modify data even by accident.
- Operator visibility (metrics, alerts) and a manual-trigger path on the management port.

**Non-Goals**

- Auto-correction. Drift is always a bug to investigate, not a state to massage.
- Cross-account consistency proofs (outside scope; per-account is the operative unit).
- Real-time drift detection (latency-tolerant; nightly is enough).
- Outbox / idempotency_record reconciliation (different concerns; could be added later).

## Decisions

### D1. Schedule — nightly at 02:00 UTC

`@Scheduled(cron = "0 0 2 * * *", zone = "UTC")`. Configurable via application properties. Default time chosen to be after typical end-of-day batch traffic in major time zones but before next-day open.

### D2. Per-account snapshot isolation — `REPEATABLE READ READ ONLY` per account

Each per-account check runs in its OWN `REPEATABLE READ READ ONLY` transaction. This:

- Guarantees the sum-check query and the chain-check query observe the same snapshot for that account, so a CREDIT/DEBIT/REVERSAL/INTEREST commit landing between the two queries does not produce false drift.
- Avoids holding one long transaction across millions of accounts, which would block VACUUM and inflate `xmin` horizon.

`READ ONLY` is documentation for the optimizer and a safety net — any write attempt in the TX fails with `TransientDataAccessResourceException`.

**Alternatives considered.** (a) One long `REPEATABLE READ` for the entire job — rejected: blocks VACUUM, inflates `xmin` horizon, single-point failure for the run. (b) Default `READ COMMITTED` — rejected: non-repeatable reads produce false drift alerts every night.

### D3. Sum check per account

`SELECT SUM(signed_amount_minor) FROM ledger_entry WHERE account_id = X` compared against `account.balance_minor`. Mismatch → `WARN` log with `accountId`, `expected` (the sum), `actual` (the cached balance); increment `reconciliation.drift.count` counter.

### D4. Chain check per account

Stream entries in `seq_no` order and assert `balance_after_minor[n] = balance_after_minor[n-1] + signed_amount_minor[n]`, with `balance_after_minor[0]` treated as `signed_amount_minor[1]` (first entry's `balance_after` equals its `signed_amount` when the implied opening is `0`). Violation → `WARN` log with `accountId`, `seqNo`, `expected`, `actual`; increment `reconciliation.chain.violations.count` counter.

### D5. Never auto-correct

The job MUST be strictly read-only — no `INSERT`, `UPDATE`, or `DELETE` against `account`, `ledger_entry`, `outbox`, or `idempotency_record`. Detected drift requires human investigation because it indicates a code bug, an unauthorized write, or storage corruption — all of which MUST NOT be hidden.

**Alternatives considered.** Auto-correct on drift — rejected: hides bugs and weakens auditability.

### D6. Manual trigger

Spring `@Endpoint` (or equivalent management hook) exposed on the segregated `management.server.port` (per [add-account-scaffold](../add-account-scaffold/) D5 management-port practice). Operator-only. The endpoint runs the job ad hoc with the same logic, useful for re-verifying after an incident.

### D7. Observability

- `reconciliation.run.duration` (timer, tag `outcome ∈ {OK, DRIFT_DETECTED, FAILED}`).
- `reconciliation.drift.count` (counter, per-drifted-account).
- `reconciliation.chain.violations.count` (counter, per-violation).
- `account.balance.drift.gauge` (gauge, no labels) — SET at end of run to the count of accounts observed with drift. Gauges are set, not incremented.

## Risks / Trade-offs

- **Run duration** scales with account count. *Mitigation*: per-account TX means the job can be interrupted (job restart resumes from the next account); the timer surfaces duration.
- **Per-account TX overhead** is higher than one batched TX, but worth it for the `xmin` horizon hygiene and the ability to interrupt cleanly.
- **The chain check requires reading every ledger row**: for a busy account with millions of entries the per-account scan dominates the job duration. *Mitigation*: the `PRIMARY KEY (account_id, seq_no)` clustering choice in [add-ledger](../add-ledger/) D9 makes the scan sequential on disk; the per-account cost is bounded by the account's lifetime entry count.

## Migration Plan

No schema changes. The job is purely a read-time consumer of state established by [add-account-management](../add-account-management/) and [add-ledger](../add-ledger/).

## Open Questions

- **Reconciliation hosting**: in-process `@Scheduled` (simpler) or out-of-process worker module (cleaner separation)? Default: in-process for v1; revisit when read load grows.
- **What to do on `FAILED` outcome**: just log + alert, or retry the failed accounts at the end of the run? Default: log + alert, no retry; the next nightly run picks it up.
