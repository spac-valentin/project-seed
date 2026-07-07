## 0. Skeleton

- [ ] 0.1 `closeaccount/` feature package: stub `CloseAccountService` (constructor with ports, `execute()` throws `UnsupportedOperationException`), stub `CloseAccountController` (`POST /api/v1/accounts/{id}/close`, delegates to service)
- [ ] 0.2 Stub `CloseAccountResponse` record (empty or minimal fields)
- [ ] 0.3 `NonZeroBalanceOnCloseException` class (extends `AccountServiceException`; body deferred)
- [ ] 0.4 Wire `CloseAccountService` bean in config

## A. Domain model

- [ ] A.1 Extend `AccountStatus.transitionTo(next)`: allow `OPEN → CLOSED` and `FROZEN → CLOSED`; reject any transition out of `CLOSED` with `InvalidStateTransitionException`
- [ ] A.2 Extend the sealed `AccountEvent` catalog with `account.closed`
- [ ] A.3 Flesh out `NonZeroBalanceOnCloseException` mapping to 409 `NON_ZERO_BALANCE_ON_CLOSE`
- [ ] A.4 Unit tests for `AccountStatus.transitionTo` covering `OPEN→CLOSED`, `FROZEN→CLOSED`, `CLOSED→*` rejection

## B. Persistence & messaging

No new persistence or messaging adapters needed — reuses existing `AccountPersistencePort.findByIdForUpdate` and outbox from `add-open-account`.

## C. Services

- [ ] C.1 Implement `CloseAccountService.execute()`: idempotency guard → `findByIdForUpdate` (lock + return `aggregateSeqNo`) → validate `status ∈ {OPEN, FROZEN}` (else 409 `INVALID_STATE_TRANSITION`) → validate `balance_minor == 0` (else 409 `NON_ZERO_BALANCE_ON_CLOSE`) → save with `status=CLOSED`, `closed_at=Instant.now()` → enqueue `account.closed` event with `previousStatus` payload field — all in one TX
- [ ] C.2 Unit tests for the service with mocked port covering each transition source (`OPEN`, `FROZEN`, `CLOSED`) and balance values

## D. Controllers & DTOs

- [ ] D.1 Finalize `CloseAccountController` wiring and response mapping
- [ ] D.2 OpenAPI annotations + examples; surface 24h idempotency contract
- [ ] D.3 Integration tests:
  - Close `OPEN` with balance 0 → 200 + `closedAt` set + `account.closed` event with `previousStatus=OPEN`
  - Close `FROZEN` with balance 0 → 200 + event with `previousStatus=FROZEN`
  - Close with seeded `balance_minor != 0` → 409 `NON_ZERO_BALANCE_ON_CLOSE`
  - Close `CLOSED` → 409 `INVALID_STATE_TRANSITION`
  - Unfreeze a `CLOSED` account → 409 `INVALID_STATE_TRANSITION` (covers the inverse direction)
  - Idempotent close replay returns cached `200`

## Build & verify

- [ ] V.1 `./gradlew :services:account-service:spotlessApply`
- [ ] V.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] V.3 `./gradlew :services:account-service:test`
- [ ] V.4 `scripts/lint.sh` clean
- [ ] V.5 `helm lint services/account-service/deploy/helm/account-service`

## OpenSpec finalization

- [ ] F.1 `openspec status --change "add-close-account"` reports all artifacts done
- [ ] F.2 After implementation and merge, run `/opsx:archive add-close-account`
