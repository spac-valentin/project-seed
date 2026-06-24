## Why

The ledger from [add-ledger](../add-ledger/) is the source of truth; the cached `balance_minor` on `account` is a maintained projection. A bug, an unauthorized write, or storage corruption could let them drift apart silently. Banking-grade auditability requires a nightly read-only job that proves `sum(ledger) == balance_minor` per account and that the ledger chain (`balance_after[n] == balance_after[n-1] + signed[n]`) is unbroken. Drift indicates a real problem — code bug, manual DB tinkering, hardware fault — and must never be auto-corrected: a human has to look.

## What Changes

- `@Scheduled(cron = "0 0 2 * * *", zone = "UTC")` reconciliation job — runs nightly at 02:00 UTC.
- Per-account sum check: `SELECT SUM(signed_amount_minor) FROM ledger_entry WHERE account_id = X` compared against `account.balance_minor`. Mismatch → `WARN` log + `reconciliation.drift.count` counter increment.
- Per-account chain check: stream entries in `seq_no` order and assert `balance_after_minor[n] = balance_after_minor[n-1] + signed_amount_minor[n]`. Violation → `WARN` log + `reconciliation.chain.violations.count` counter increment.
- Each per-account check runs in its OWN `REPEATABLE READ READ ONLY` transaction so the sum and chain queries observe a consistent snapshot (no false alerts from concurrent commits), without holding one long TX for the entire job.
- Strict read-only enforcement: the TX access mode is `READ ONLY` so any accidental `INSERT/UPDATE/DELETE` against `account`, `ledger_entry`, `outbox`, or `idempotency_record` fails fast at the database.
- Manual trigger via an actuator endpoint exposed on the management port (per the management-port segregation introduced by [add-account-scaffold](../add-account-scaffold/) and reinforced operationally here).
- `account.balance.drift.gauge` SET at end of run to the count of accounts observed with drift (gauges are set, not incremented).
- Outcome metrics: `reconciliation.run.duration` timer with `outcome` tag (`OK | DRIFT_DETECTED | FAILED`).

## Capabilities

### New Capabilities

- `reconciliation`: nightly `@Scheduled` job validating per-account `sum(ledger) == balance_minor` and ledger-chain integrity, metrics + alerting on drift, read-only TX enforcement, snapshot isolation per account, manual trigger via management-port actuator endpoint.

## Impact

- **New feature package** under `services/account-service/reconciliation/`.
- **Depends on** [add-account-management](../add-account-management/) (`account.balance_minor`) and [add-ledger](../add-ledger/) (`ledger_entry` rows, chain semantics).
- **No new Flyway migrations** — the reconciliation job is read-only.
- **No new libs.versions.toml entries**.
- **New Micrometer metrics**: `account.balance.drift.gauge`, `reconciliation.drift.count`, `reconciliation.chain.violations.count`, `reconciliation.run.duration` (timer with `outcome` tag).
- **New actuator endpoint** for ad-hoc trigger, exposed on the segregated management port (introduced by [add-account-scaffold](../add-account-scaffold/)).
- **New runbook entries** in `docs/runbooks/account-service-on-call.md`: alert on any non-zero drift gauge; playbook for investigating drift (it always indicates a real bug or corruption).
