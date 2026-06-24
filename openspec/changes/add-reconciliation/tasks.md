> This change introduces the nightly reconciliation job that validates `sum(ledger) == balance_minor` and the ledger chain (`balance_after[n] = balance_after[n-1] + signed[n]`) per account. Read-only — never auto-corrects.

## 1. Reconciliation job

- [ ] 1.1 `reconciliation/` feature package: `ReconciliationJob` `@Scheduled(cron="0 0 2 * * *", zone="UTC")`. Each per-account check MUST run inside its own `REPEATABLE READ READ ONLY` transaction so the sum check and chain check observe a consistent snapshot. The job MUST NOT hold one long TX for the whole run (avoids `xmin` horizon inflation)
- [ ] 1.2 Sum check per account: `SELECT SUM(signed_amount_minor) FROM ledger_entry WHERE account_id = X` compared against `account.balance_minor`; `WARN` log on drift with `accountId`, `expected`, `actual`; increment `reconciliation.drift.count` counter
- [ ] 1.3 Chain check per account streaming `seqNo` order; assert `balance_after_minor[n] = balance_after_minor[n-1] + signed_amount_minor[n]`; `WARN` log + `reconciliation.chain.violations.count` on violation
- [ ] 1.4 Read-only guard: TX access mode `READ ONLY` so any write attempt fails fast with `TransientDataAccessResourceException`
- [ ] 1.5 Schedule cron expression configurable via application properties

## 2. Manual trigger

- [ ] 2.1 Expose actuator endpoint to trigger the job ad hoc with the same logic; MUST be exposed on the segregated `management.server.port` (per `add-account-scaffold` management-port practice), NOT on the main HTTP port

## 3. Metrics

- [ ] 3.1 `reconciliation.run.duration` timer with `outcome` tag (`OK | DRIFT_DETECTED | FAILED`)
- [ ] 3.2 `reconciliation.drift.count` counter (per-drifted-account, no tags)
- [ ] 3.3 `reconciliation.chain.violations.count` counter (per-violation, no tags)
- [ ] 3.4 `account.balance.drift.gauge` SET at end of run to the count of accounts observed with drift (gauges are set, not incremented)

## 4. Runbook

- [ ] 4.1 Extend `docs/runbooks/account-service-on-call.md` with reconciliation alerts: `account.balance.drift.gauge > 0` (sum/chain mismatch — investigate before next reconciliation), `reconciliation.run.duration.outcome=FAILED` (job exception — re-run via management endpoint after fixing); playbook for each
- [ ] 4.2 Document that drift NEVER triggers auto-correction; investigation steps for each drift type

## 5. Integration tests

- [ ] 5.1 Healthy run reports `OK`; no drift counter increments
- [ ] 5.2 Deliberately corrupt cached balance → `DRIFT_DETECTED`, counter increments, account row NOT modified
- [ ] 5.3 Deliberately corrupt a `balance_after_minor` → chain violation logged, counter increments
- [ ] 5.4 Job throws → `FAILED` outcome, exception logged at `ERROR`
- [ ] 5.5 Concurrent CREDIT committed between sum-check and chain-check phases for an account → snapshot stable, NO false drift reported
- [ ] 5.6 Read-only enforcement: any insert/update/delete attempt in the TX fails fast
- [ ] 5.7 Management endpoint triggers an ad-hoc run; verify it's only reachable on the management port

## 6. Build & verify

- [ ] 6.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 6.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 6.3 `./gradlew :services:account-service:test`
- [ ] 6.4 `./gradlew :services:account-service:buildHealth` clean
- [ ] 6.5 `scripts/lint.sh` clean
- [ ] 6.6 `helm lint services/account-service/deploy/helm/account-service` still passes; the chart may need an annotation/probe update if the management port is exposed separately

## 7. OpenSpec finalization

- [ ] 7.1 `openspec status --change "add-reconciliation"` reports all artifacts done
- [ ] 7.2 After implementation and merge, run `/opsx:archive add-reconciliation`
