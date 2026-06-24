## 1. Reconciliation job

- [ ] 1.1 `reconciliation/` feature package: `ReconciliationJob` `@Scheduled(cron="0 0 2 * * *", zone="UTC")`
- [ ] 1.2 Iterate accounts in batches; each per-account check MUST run inside its own `REPEATABLE READ READ ONLY` transaction (use `@Transactional(isolation = REPEATABLE_READ, readOnly = true)` or programmatic TX boundary)
- [ ] 1.3 Sum check per account: `SELECT SUM(signed_amount_minor) FROM ledger_entry WHERE account_id = X` compared against `account.balance_minor`; `WARN` log on drift with `accountId`, `expected`, `actual`; increment `reconciliation.drift.count`
- [ ] 1.4 Chain check per account streaming `seqNo` order; assert `balance_after_minor[n] = balance_after_minor[n-1] + signed_amount_minor[n]`; `WARN` log + `reconciliation.chain.violations.count` on violation
- [ ] 1.5 Read-only guard: TX access mode `READ ONLY` so any write attempt fails fast with `TransientDataAccessResourceException`
- [ ] 1.6 Schedule cron configurable via `account-service.reconciliation.cron` (default `0 0 2 * * *`)

## 2. Manual trigger

- [ ] 2.1 Expose actuator endpoint `@Endpoint("reconciliation")` (or equivalent) to trigger ad hoc with the same logic; MUST be exposed on the segregated `management.server.port` (per `add-account-scaffold` D5), NOT on the main HTTP port
- [ ] 2.2 Endpoint accepts an optional `accountId` to scope to a single account

## 3. Metrics

- [ ] 3.1 `reconciliation.run.duration` timer with `outcome` tag (`OK | DRIFT_DETECTED | FAILED`)
- [ ] 3.2 `reconciliation.drift.count` counter (per-drifted-account, no tags)
- [ ] 3.3 `reconciliation.chain.violations.count` counter (per-violation, no tags)
- [ ] 3.4 `account.balance.drift.gauge` SET at end of run to the count of accounts observed with drift (gauges are set, not incremented)

## 4. Runbook

- [ ] 4.1 Extend `docs/runbooks/account-service-on-call.md` with reconciliation alerts:
  - `account.balance.drift.gauge > 0`: sum/chain mismatch — investigate before the next reconciliation
  - `reconciliation.run.duration.outcome=FAILED`: job exception — re-run via management endpoint after fixing
- [ ] 4.2 Playbook: drift NEVER triggers auto-correction; the investigation flow is to look at the ledger for the affected accounts and identify the offending entry / corrupted balance

## 5. Tests

- [ ] 5.1 Healthy run reports `OK`; no drift counter increments; gauge stays at `0`
- [ ] 5.2 Deliberately corrupt cached balance for one account → `DRIFT_DETECTED`; counter increments; account row NOT modified; gauge set to `1`
- [ ] 5.3 Deliberately corrupt one `balance_after_minor` in `ledger_entry` → chain violation logged; counter increments
- [ ] 5.4 Job throws exception → `FAILED` outcome, ERROR log
- [ ] 5.5 Concurrent CREDIT committed between sum-check and chain-check phases for an account → snapshot stable, NO false drift reported (the key test for the REPEATABLE READ choice)
- [ ] 5.6 Read-only enforcement: any insert/update/delete attempt in the TX fails fast
- [ ] 5.7 Management endpoint triggers an ad-hoc run; verify it's NOT reachable on the main HTTP port (only on the management port)
- [ ] 5.8 Manual trigger scoped to one account checks only that account

## 6. Build & verify

- [ ] 6.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 6.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 6.3 `./gradlew :services:account-service:test`
- [ ] 6.4 `./gradlew :services:account-service:buildHealth` clean
- [ ] 6.5 `scripts/lint.sh` clean
- [ ] 6.6 `helm lint services/account-service/deploy/helm/account-service`

## 7. OpenSpec finalization

- [ ] 7.1 `openspec status --change "add-reconciliation"` reports all artifacts done
- [ ] 7.2 After implementation and merge, run `/opsx:archive add-reconciliation`
