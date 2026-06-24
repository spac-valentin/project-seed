## Why

The ledger is the source of truth; the cached `account.balance_minor` is a maintained projection. After credit, debit, reversal, and interest all write through that path, a bug, an unauthorized write, or storage corruption could silently let the two drift apart. This change introduces a nightly read-only job that proves `sum(ledger) == balance_minor` per account AND that the ledger chain (`balance_after[n] == balance_after[n-1] + signed[n]`) is unbroken — the last operational safety net. Drift always indicates a real problem; the job alerts but never auto-corrects.

## What Changes

- `@Scheduled(cron = "0 0 2 * * *", zone = "UTC")` reconciliation job running nightly at 02:00 UTC.
- Per-account sum check: `SELECT SUM(signed_amount_minor) FROM ledger_entry WHERE account_id = X` compared against `account.balance_minor`. Mismatch → `WARN` log + `reconciliation.drift.count` counter increment.
- Per-account chain check: stream entries in `seq_no` order and assert `balance_after_minor[n] = balance_after_minor[n-1] + signed_amount_minor[n]`. Violation → `WARN` log + `reconciliation.chain.violations.count` counter increment.
- Each per-account check runs in its OWN `REPEATABLE READ READ ONLY` transaction so the sum and chain queries observe a consistent snapshot (no false alerts from concurrent commits); the job MUST NOT hold one long TX across all accounts.
- Strict read-only enforcement: TX access mode `READ ONLY` so any accidental write attempt fails fast with `TransientDataAccessResourceException`.
- Manual trigger via an actuator endpoint on the management port (per [add-account-scaffold](../add-account-scaffold/) D5).
- `account.balance.drift.gauge` SET at end of run to the count of accounts observed with drift.
- `reconciliation.run.duration` timer with `outcome` tag (`OK | DRIFT_DETECTED | FAILED`).
- Runbook entries: alert thresholds + playbook for triaging drift (it always indicates a real bug or corruption — never massage the data).

## Capabilities

### New Capabilities

- `reconciliation`: nightly `@Scheduled` job validating per-account sum and chain integrity, snapshot isolation per account, strict read-only, never auto-corrects, manual trigger via management-port actuator, drift / duration metrics.

## Impact

- **Depends on** [add-credit-account](../add-credit-account/) (ledger schema), [add-debit-account](../add-debit-account/), [add-reverse-entry](../add-reverse-entry/), [add-overdraft-interest](../add-overdraft-interest/) (all the rows the job validates).
- **Depends on** [add-list-accounts](../add-list-accounts/) (`account.balance_minor` column).
- **Depends on** [add-account-scaffold](../add-account-scaffold/) (management-port segregation).
- **No new Flyway migration** — the job is purely read-only.
- **No new libs**.
- **No Helm chart changes** beyond optional probe / annotation updates to expose the management port.
- **New feature package**: `reconciliation/`.
- **New Micrometer metrics**: `account.balance.drift.gauge`, `reconciliation.drift.count`, `reconciliation.chain.violations.count`, `reconciliation.run.duration` (timer with `outcome` tag).
- **New runbook section** in `docs/runbooks/account-service-on-call.md`.
