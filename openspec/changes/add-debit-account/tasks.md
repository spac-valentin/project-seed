## 1. Domain + errors

- [ ] 1.1 Extend the sealed `AccountEvent` catalog with `account.debited`
- [ ] 1.2 Add `InsufficientFundsException` (→ 409 `INSUFFICIENT_FUNDS`) and `AccountFrozenException` (→ 409 `ACCOUNT_FROZEN`) to shared kernel
- [ ] 1.3 Map the DB `CheckConstraintViolationException` on the overdraft constraint to `409 INSUFFICIENT_FUNDS` (backstop)

## 2. Limits

- [ ] 2.1 Add service-level config `account-service.limits.max-single-debit-minor` (default `100_000_000`)

## 3. Debit endpoint

- [ ] 3.1 `debitaccount/` feature package: `DebitAccountService`, `DebitAccountController` (`POST /api/v1/accounts/{id}/debit`), `DebitRequest(Money amount, String reason?)`, `LedgerEntryResponse`
- [ ] 3.2 Service flow: idempotency guard → `findByIdForUpdate` on account → reject if `FROZEN` (409 `ACCOUNT_FROZEN`) or `CLOSED` (409 `ACCOUNT_CLOSED`) → validate currency match, positive amount, decimal scale, per-op cap → compute `prospectiveBalance = balance - amount`; if `< -overdraftLimitMinor` → 409 `INSUFFICIENT_FUNDS` → compute `seqNo = nextSeqNo(accountId)`, insert `DEBIT` row with `signedAmountMinor = -amount`, `effective_overdraft_limit_minor` copied from account, update `account.balance_minor`, emit `account.debited` event — all in one TX
- [ ] 3.3 `account.debit.count` counter (tags: `currency`, `outcome`)
- [ ] 3.4 OpenAPI annotations + examples; surface 24h idempotency contract

## 4. Tests

- [ ] 4.1 Unit tests for `DebitAccountService` with mocked ports
- [ ] 4.2 Integration tests:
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
- [ ] 4.3 BDD: "Customer withdraws money" and "Customer is denied withdrawal beyond overdraft"

## 5. Build & verify

- [ ] 5.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 5.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 5.3 `./gradlew :services:account-service:test`
- [ ] 5.4 `scripts/lint.sh` clean
- [ ] 5.5 `helm lint services/account-service/deploy/helm/account-service`

## 6. OpenSpec finalization

- [ ] 6.1 `openspec status --change "add-debit-account"` reports all artifacts done
- [ ] 6.2 After implementation and merge, run `/opsx:archive add-debit-account`
