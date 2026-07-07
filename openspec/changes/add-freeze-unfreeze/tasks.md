## 0. Skeleton

- [ ] 0.1 Add `FreezeReason` enum `{ SUSPECTED_FRAUD, COURT_ORDER, KYC_INCOMPLETE, OPERATIONAL, OTHER }` in `model/`
- [ ] 0.2 `freezeaccount/` feature package: stub `FreezeAccountService`, stub `FreezeAccountController` (`POST /api/v1/accounts/{id}/freeze`), `FreezeRequest(FreezeReason reason)` record
- [ ] 0.3 `unfreezeaccount/` feature package: stub `UnfreezeAccountService`, stub `UnfreezeAccountController` (`POST /api/v1/accounts/{id}/unfreeze`), `UnfreezeRequest(FreezeReason reason)` record
- [ ] 0.4 Wire both service beans in config

## A. Domain model

- [ ] A.1 Extend `AccountStatus.transitionTo(next)` to allow `OPEN → FROZEN` and `FROZEN → OPEN`; reject others with `InvalidStateTransitionException`
- [ ] A.2 Extend the sealed `AccountEvent` catalog with `account.frozen` and `account.unfrozen`
- [ ] A.3 Unit tests for `AccountStatus.transitionTo` covering `OPEN→FROZEN`, `FROZEN→OPEN`, and rejections

## B. Persistence & messaging

No new persistence or messaging adapters needed — reuses existing `AccountPersistencePort.findByIdForUpdate` and outbox from `add-open-account`.

## C. Services

- [ ] C.1 Implement `FreezeAccountService`: idempotency guard → `findByIdForUpdate` (lock + return `aggregateSeqNo`) → validate `status == OPEN` (else 409 `INVALID_STATE_TRANSITION`) → save with `status=FROZEN` → enqueue `account.frozen` event in same TX
- [ ] C.2 Implement `UnfreezeAccountService`: idempotency guard → `findByIdForUpdate` → validate `status == FROZEN` (else 409 `INVALID_STATE_TRANSITION`) → save with `status=OPEN` → enqueue `account.unfrozen` event
- [ ] C.3 Unit tests for both services with mocked ports

## D. Controllers & DTOs

- [ ] D.1 Finalize `FreezeAccountController` and `UnfreezeAccountController` wiring and response mapping
- [ ] D.2 OpenAPI annotations + examples for both endpoints; surface 24h idempotency contract
- [ ] D.3 Integration tests:
  - Freeze `OPEN` → `200` + `account.frozen` event with monotonic `aggregateSeqNo`
  - Freeze `FROZEN` (same idem-key) → cached `200` replay
  - Freeze `FROZEN` (different idem-key) → 409 `INVALID_STATE_TRANSITION`
  - Freeze `CLOSED` → 409 `INVALID_STATE_TRANSITION` (`CLOSED` not yet reachable; seed via test fixture or skip until `add-close-account`)
  - Invalid `reason` value → 422
  - Unfreeze `FROZEN` → 200 + `account.unfrozen` event
  - Unfreeze `OPEN` → 409 `INVALID_STATE_TRANSITION`
  - Lock-timeout simulation → 503 `RESOURCE_BUSY` with `Retry-After: 1`

## Build & verify

- [ ] V.1 `./gradlew :services:account-service:spotlessApply`
- [ ] V.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] V.3 `./gradlew :services:account-service:test`
- [ ] V.4 `scripts/lint.sh` clean
- [ ] V.5 `helm lint services/account-service/deploy/helm/account-service`

## OpenSpec finalization

- [ ] F.1 `openspec status --change "add-freeze-unfreeze"` reports all artifacts done
- [ ] F.2 After implementation and merge, run `/opsx:archive add-freeze-unfreeze`
