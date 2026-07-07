## 0. Skeleton

- [ ] 0.1 `reconciliation/` feature package: stub `ReconciliationJob` `@Scheduled(cron="0 0 2 * * *", zone="UTC")` with empty body
- [ ] 0.2 Stub `ReconciliationService` with method signatures for sum-check and chain-check
- [ ] 0.3 Wire beans in config; schedule cron configurable via `account-service.reconciliation.cron` (default `0 0 2 * * *`)

## A. Domain model

No new domain entities — reconciliation reads existing `Account` and `LedgerEntry` models.

## B. Persistence & messaging

- [ ] B.1 Add query methods to persistence ports for reconciliation:
  - `SELECT SUM(signed_amount_minor) FROM ledger_entry WHERE account_id = X`
  - Streaming `seqNo`-ordered ledger entries for chain validation
- [ ] B.2 Each per-account check MUST run inside its own `REPEATABLE READ READ ONLY` transaction (use `@Transactional(isolation = REPEATABLE_READ, readOnly = true)` or programmatic TX boundary)
- [ ] B.3 Read-only guard: TX access mode `READ ONLY` so any write attempt fails fast with `TransientDataAccessResourceException`

## C. Services

- [ ] C.1 Implement `ReconciliationService`:
  - Iterate accounts in batches
  - Sum check per account: compare `SUM(signed_amount_minor)` against `account.balance_minor`; `WARN` log on drift with `accountId`, `expected`, `actual`; increment `reconciliation.drift.count`
  - Chain check per account streaming `seqNo` order; assert `balance_after_minor[n] = balance_after_minor[n-1] + signed_amount_minor[n]`; `WARN` log + `reconciliation.chain.violations.count` on violation
- [ ] C.2 Implement `ReconciliationJob`: delegates to service, handles batch iteration
- [ ] C.3 Unit tests for reconciliation logic with mocked ports

## D. Controllers & DTOs

- [ ] D.1 Expose actuator endpoint `@Endpoint("reconciliation")` (or equivalent) to trigger ad hoc; MUST be exposed on the segregated `management.server.port` (per `add-account-scaffold` D5), NOT on the main HTTP port
- [ ] D.2 Endpoint accepts an optional `accountId` to scope to a single account
- [ ] D.3 Integration tests:
  - Healthy run reports `OK`; no drift counter increments; gauge stays at `0`
  - Deliberately corrupt cached balance for one account → `DRIFT_DETECTED`; counter increments; account row NOT modified; gauge set to `1`
  - Deliberately corrupt one `balance_after_minor` in `ledger_entry` → chain violation logged; counter increments
  - Job throws exception → `FAILED` outcome, ERROR log
  - Concurrent CREDIT committed between sum-check and chain-check phases for an account → snapshot stable, NO false drift reported (the key test for the REPEATABLE READ choice)
  - Read-only enforcement: any insert/update/delete attempt in the TX fails fast
  - Management endpoint triggers an ad-hoc run; verify it's NOT reachable on the main HTTP port (only on the management port)
  - Manual trigger scoped to one account checks only that account

## E. Cross-cutting

- [ ] E.1 `reconciliation.run.duration` timer with `outcome` tag (`OK | DRIFT_DETECTED | FAILED`)
- [ ] E.2 `reconciliation.drift.count` counter (per-drifted-account, no tags)
- [ ] E.3 `reconciliation.chain.violations.count` counter (per-violation, no tags)
- [ ] E.4 `account.balance.drift.gauge` SET at end of run to the count of accounts observed with drift (gauges are set, not incremented)
- [ ] E.5 Extend `docs/runbooks/account-service-on-call.md` with reconciliation alerts:
  - `account.balance.drift.gauge > 0`: sum/chain mismatch — investigate before the next reconciliation
  - `reconciliation.run.duration.outcome=FAILED`: job exception — re-run via management endpoint after fixing
- [ ] E.6 Playbook: drift NEVER triggers auto-correction; the investigation flow is to look at the ledger for the affected accounts and identify the offending entry / corrupted balance

## Build & verify

- [ ] V.1 `./gradlew :services:account-service:spotlessApply`
- [ ] V.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] V.3 `./gradlew :services:account-service:test`
- [ ] V.4 `./gradlew :services:account-service:buildHealth` clean
- [ ] V.5 `scripts/lint.sh` clean
- [ ] V.6 `helm lint services/account-service/deploy/helm/account-service`

## OpenSpec finalization

- [ ] F.1 `openspec status --change "add-reconciliation"` reports all artifacts done
- [ ] F.2 After implementation and merge, run `/opsx:archive add-reconciliation`
