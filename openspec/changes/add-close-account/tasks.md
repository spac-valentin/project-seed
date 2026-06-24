## 1. Domain

- [ ] 1.1 Extend `AccountStatus.transitionTo(next)`: allow `OPEN → CLOSED` and `FROZEN → CLOSED`; reject any transition out of `CLOSED` with `InvalidStateTransitionException`
- [ ] 1.2 Extend the sealed `AccountEvent` catalog with `account.closed`
- [ ] 1.3 Add `NonZeroBalanceOnCloseException` (extends `AccountServiceException`); maps to 409 `NON_ZERO_BALANCE_ON_CLOSE`

## 2. Close endpoint

- [ ] 2.1 `closeaccount/` feature package: `CloseAccountService`, `CloseAccountController` (`POST /api/v1/accounts/{id}/close`)
- [ ] 2.2 Service flow: idempotency guard → `findByIdForUpdate` (lock + return `aggregateSeqNo`) → validate `status ∈ {OPEN, FROZEN}` (else 409 `INVALID_STATE_TRANSITION`) → validate `balance_minor == 0` (else 409 `NON_ZERO_BALANCE_ON_CLOSE`) → save with `status=CLOSED`, `closed_at=Instant.now()` → enqueue `account.closed` event with `previousStatus` payload field — all in one TX
- [ ] 2.3 OpenAPI annotations + examples; surface 24h idempotency contract

## 3. Tests

- [ ] 3.1 Unit tests for the service with mocked port covering each transition source (`OPEN`, `FROZEN`, `CLOSED`) and balance values
- [ ] 3.2 Integration tests:
  - Close `OPEN` with balance 0 → 200 + `closedAt` set + `account.closed` event with `previousStatus=OPEN`
  - Close `FROZEN` with balance 0 → 200 + event with `previousStatus=FROZEN`
  - Close with seeded `balance_minor != 0` → 409 `NON_ZERO_BALANCE_ON_CLOSE`
  - Close `CLOSED` → 409 `INVALID_STATE_TRANSITION`
  - Unfreeze a `CLOSED` account → 409 `INVALID_STATE_TRANSITION` (covers the inverse direction)
  - Idempotent close replay returns cached `200`

## 4. Build & verify

- [ ] 4.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 4.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 4.3 `./gradlew :services:account-service:test`
- [ ] 4.4 `scripts/lint.sh` clean
- [ ] 4.5 `helm lint services/account-service/deploy/helm/account-service`

## 5. OpenSpec finalization

- [ ] 5.1 `openspec status --change "add-close-account"` reports all artifacts done
- [ ] 5.2 After implementation and merge, run `/opsx:archive add-close-account`
