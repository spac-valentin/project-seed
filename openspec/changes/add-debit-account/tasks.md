## 0. Skeleton

- [ ] 0.1 `debitaccount/` feature package: stub `DebitAccountService`, stub `DebitAccountController` (`POST /api/v1/accounts/{id}/debit`), `DebitRequest(Money amount, String reason?)` record, `LedgerEntryResponse` record
- [ ] 0.2 Add error types: `InsufficientFundsException`, `AccountFrozenException` (bodies deferred)
- [ ] 0.3 Wire `DebitAccountService` bean in config

## A. Domain model

- [ ] A.1 Extend the sealed `AccountEvent` catalog with `account.debited`
- [ ] A.2 Flesh out `InsufficientFundsException` → 409 `INSUFFICIENT_FUNDS` and `AccountFrozenException` → 409 `ACCOUNT_FROZEN` mappings in `GlobalExceptionHandler`
- [ ] A.3 Map the DB `CheckConstraintViolationException` on the overdraft constraint to `409 INSUFFICIENT_FUNDS` (backstop)

## B. Persistence & messaging

No new persistence or messaging adapters needed — reuses `LedgerPersistencePort` and outbox from `add-credit-account` / `add-open-account`.

## C. Services

- [ ] C.1 Add service-level config `account-service.limits.max-single-debit-minor` (default `100_000_000`)
- [ ] C.2 Implement `DebitAccountService`: idempotency guard → `findByIdForUpdate` on account → reject if `FROZEN` (409 `ACCOUNT_FROZEN`) or `CLOSED` (409 `ACCOUNT_CLOSED`) → validate currency match, positive amount, decimal scale, per-op cap → compute `prospectiveBalance = balance - amount`; if `< -overdraftLimitMinor` → 409 `INSUFFICIENT_FUNDS` → compute `seqNo = nextSeqNo(accountId)`, insert `DEBIT` row with `signedAmountMinor = -amount`, `effective_overdraft_limit_minor` copied from account, update `account.balance_minor`, emit `account.debited` event — all in one TX
- [ ] C.3 Unit tests for `DebitAccountService` with mocked ports

## D. Controllers & DTOs

- [ ] D.1 Finalize `DebitAccountController` wiring and response mapping
- [ ] D.2 `account.debit.count` counter (tags: `currency`, `outcome`)
- [ ] D.3 OpenAPI annotations + examples; surface 24h idempotency contract
- [ ] D.4 Integration tests:
  - Debit within balance → 200 + new balance + ledger row + `account.debited` event
  - Debit using overdraft (within limit) → 200 + negative balance
  - Debit exceeding overdraft → 409 `INSUFFICIENT_FUNDS` + no row + no event
  - Debit on `FROZEN` → 409 `ACCOUNT_FROZEN`
  - Debit on `CLOSED` → 409 `ACCOUNT_CLOSED`
  - Over cap → 422 `OVER_LIMIT`
  - Currency mismatch → 422 `CURRENCY_MISMATCH`
  - Wrong decimal scale → 422 `INVALID_AMOUNT`
  - Idempotent replay → no duplicate row/event
  - Concurrent debit×2 of full balance → exactly one succeeds with the other getting `INSUFFICIENT_FUNDS` (or 503 `RESOURCE_BUSY` if lock timeout fires); ledger contains one DEBIT row
  - DB CHECK backstop: simulate skipping the app-layer overdraft check; insert hits the CHECK constraint; mapped to 409 `INSUFFICIENT_FUNDS`
- [ ] D.5 BDD: "Customer withdraws money" and "Customer is denied withdrawal beyond overdraft"

## Build & verify

- [ ] V.1 `./gradlew :services:account-service:spotlessApply`
- [ ] V.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] V.3 `./gradlew :services:account-service:test`
- [ ] V.4 `scripts/lint.sh` clean
- [ ] V.5 `helm lint services/account-service/deploy/helm/account-service`

## OpenSpec finalization

- [ ] F.1 `openspec status --change "add-debit-account"` reports all artifacts done
- [ ] F.2 After implementation and merge, run `/opsx:archive add-debit-account`
