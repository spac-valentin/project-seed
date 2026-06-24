## 1. Domain + enum

- [ ] 1.1 Add `FreezeReason` enum `{ SUSPECTED_FRAUD, COURT_ORDER, KYC_INCOMPLETE, OPERATIONAL, OTHER }`
- [ ] 1.2 Extend `AccountStatus.transitionTo(next)` to allow `OPEN → FROZEN` and `FROZEN → OPEN`; reject others with `InvalidStateTransitionException`
- [ ] 1.3 Extend the sealed `AccountEvent` catalog with `account.frozen` and `account.unfrozen`

## 2. Freeze endpoint

- [ ] 2.1 `freezeaccount/` feature package: `FreezeAccountService`, `FreezeAccountController` (`POST /api/v1/accounts/{id}/freeze`), `FreezeRequest(FreezeReason reason)`, `AccountResponse`
- [ ] 2.2 Service flow: idempotency guard → `findByIdForUpdate` (lock + return `aggregateSeqNo`) → validate `status == OPEN` (else 409 `INVALID_STATE_TRANSITION`) → save with `status=FROZEN` → enqueue `account.frozen` event in same TX
- [ ] 2.3 OpenAPI annotations + examples; surface 24h idempotency contract

## 3. Unfreeze endpoint

- [ ] 3.1 `unfreezeaccount/` feature package: `UnfreezeAccountService`, `UnfreezeAccountController` (`POST /api/v1/accounts/{id}/unfreeze`), `UnfreezeRequest(FreezeReason reason)`
- [ ] 3.2 Service flow: idempotency guard → `findByIdForUpdate` → validate `status == FROZEN` (else 409 `INVALID_STATE_TRANSITION`) → save with `status=OPEN` → enqueue `account.unfrozen` event
- [ ] 3.3 OpenAPI annotations + examples

## 4. Tests

- [ ] 4.1 Unit tests for both services with mocked ports
- [ ] 4.2 Integration tests:
  - Freeze `OPEN` → `200` + `account.frozen` event with monotonic `aggregateSeqNo`
  - Freeze `FROZEN` (same idem-key) → cached `200` replay
  - Freeze `FROZEN` (different idem-key) → 409 `INVALID_STATE_TRANSITION`
  - Freeze `CLOSED` → 409 `INVALID_STATE_TRANSITION` (`CLOSED` not yet reachable; seed via test fixture or skip until `add-close-account`)
  - Invalid `reason` value → 422
  - Unfreeze `FROZEN` → 200 + `account.unfrozen` event
  - Unfreeze `OPEN` → 409 `INVALID_STATE_TRANSITION`
  - Lock-timeout simulation → 503 `RESOURCE_BUSY` with `Retry-After: 1`

## 5. Build & verify

- [ ] 5.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 5.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 5.3 `./gradlew :services:account-service:test`
- [ ] 5.4 `scripts/lint.sh` clean
- [ ] 5.5 `helm lint services/account-service/deploy/helm/account-service`

## 6. OpenSpec finalization

- [ ] 6.1 `openspec status --change "add-freeze-unfreeze"` reports all artifacts done
- [ ] 6.2 After implementation and merge, run `/opsx:archive add-freeze-unfreeze`
