> Heavy change: introduces the entire ledger capability and lifts the openingDeposit stub from add-open-account.

## 1. Ledger schema

- [ ] 1.1 Flyway `V004__ledger_entry.sql`:
  - Columns: `id UUID`, `account_id UUID NOT NULL`, `seq_no BIGINT NOT NULL`, `type VARCHAR NOT NULL` (one of `CREDIT|DEBIT|REVERSAL|INTEREST` — full enum reserved up front), `signed_amount_minor BIGINT NOT NULL`, `currency CHAR(3) NOT NULL`, `balance_after_minor BIGINT NOT NULL`, `effective_overdraft_limit_minor BIGINT NOT NULL`, `correlation_id UUID NULL`, `idempotency_key VARCHAR(255) NULL`, `actor_id VARCHAR NOT NULL`, `posted_at TIMESTAMPTZ NOT NULL`
  - `PRIMARY KEY (account_id, seq_no)` — composite, account-first, deliberate
  - Partial `UNIQUE(account_id, idempotency_key) WHERE idempotency_key IS NOT NULL`
  - Partial `UNIQUE(correlation_id) WHERE type = 'REVERSAL'` — reserved for `add-reverse-entry` but the index lands now
  - `INDEX(account_id, posted_at DESC)` — for filtered statement queries by `add-list-entries`
  - FK to `account(id)`
  - `CHECK (type IN ('REVERSAL', 'INTEREST') OR balance_after_minor >= -effective_overdraft_limit_minor)`

## 2. Domain + persistence

- [ ] 2.1 Add domain entity `LedgerEntry` (record), enum `LedgerEntryType { CREDIT, DEBIT, REVERSAL, INTEREST }`
- [ ] 2.2 Define `LedgerPersistencePort`: `insert(LedgerEntry)` (entry carries `effective_overdraft_limit_minor` captured from the locked account), `findById`, `findByAccountAndIdempotencyKey`, `nextSeqNo(accountId)` invoked inside the locked critical section
- [ ] 2.3 `LedgerEntryJdbcAdapter` using `JdbcClient` (raw SQL per design D9). The adapter MUST catch the partial `UNIQUE(account_id, idempotency_key)` violation and surface it as a typed exception so the controller / guard can return the appropriate idempotency conflict response

## 3. Open extension (lift stub-reject)

- [ ] 3.1 Extend `OpenAccountService` (from `add-open-account`) to accept `openingDeposit` end-to-end:
  - Validate `openingDeposit.currency == request.currency` else 422 `CURRENCY_MISMATCH`
  - Validate `openingDeposit.amount > 0` and decimal scale matches currency else 422 `INVALID_AMOUNT`
  - In the same DB TX: insert account row, then insert `CREDIT` ledger entry with `seqNo=1`, `idempotencyKey = <open request's Idempotency-Key>`, `effective_overdraft_limit_minor` copied from the new account, update `account.balance_minor`, emit BOTH `account.opened` (`aggregateSeqNo=1`) and `account.credited` (`aggregateSeqNo=2`)
- [ ] 3.2 Remove the `OPENING_DEPOSIT_NOT_YET_SUPPORTED` rejection branch
- [ ] 3.3 Update `OpenAccountService` unit + integration tests to cover the new flow

## 4. Limits

- [ ] 4.1 Add service-level config `account-service.limits.max-single-credit-minor` (default `100_000_000`)
- [ ] 4.2 Wire into the credit endpoint and (for parity) into the openingDeposit path
- [ ] 4.3 Add `OverLimitException` (→ 422 `OVER_LIMIT`) and `InvalidAmountException` (→ 422 `INVALID_AMOUNT`) and `CurrencyMismatchException` (→ 422 `CURRENCY_MISMATCH`) to shared kernel

## 5. Credit endpoint

- [ ] 5.1 `creditaccount/` feature package: `CreditAccountService`, `CreditAccountController` (`POST /api/v1/accounts/{id}/credit`), `CreditRequest(Money amount, String reason?)`, `LedgerEntryResponse`
- [ ] 5.2 Service flow: idempotency guard → `findByIdForUpdate` on account → reject if `CLOSED` (409 `ACCOUNT_CLOSED`) → validate currency match, positive amount, decimal scale, per-op cap → compute `seqNo = nextSeqNo(accountId)`, insert `CREDIT` row with `effective_overdraft_limit_minor` copied from account, update `account.balance_minor`, emit `account.credited` event with the assigned `aggregateSeqNo` (payload includes the ledger row's `seqNo`) — all in one TX
- [ ] 5.3 `account.credit.count` counter (tags: `currency`, `outcome`)
- [ ] 5.4 OpenAPI annotations + examples; surface 24h idempotency contract

## 6. Outbox catalog extension

- [ ] 6.1 Extend the sealed `AccountEvent` catalog with `account.credited`
- [ ] 6.2 Define `account.credited` event payload: `accountId`, `entryId`, `seqNo` (ledger-chain seq), `amount` (Money), `balanceAfterMinor`, `actorId`, `postedAt`, `reason?`

## 7. Tests

- [ ] 7.1 Unit tests for `CreditAccountService` with mocked ports, including `effective_overdraft_limit_minor` propagation
- [ ] 7.2 Integration tests:
  - Credit on `OPEN` → 200 + ledger row + cached balance match + `account.credited` event
  - Credit on `FROZEN` → allowed
  - Credit on `CLOSED` → 409 `ACCOUNT_CLOSED`
  - Non-positive amount → 422 `INVALID_AMOUNT`
  - Wrong decimal scale → 422 `INVALID_AMOUNT`
  - Currency mismatch → 422 `CURRENCY_MISMATCH`
  - Over cap → 422 `OVER_LIMIT`
  - Idempotent replay → no duplicate ledger row, no duplicate event
  - Two concurrent credits race → both succeed in serial order with monotonic `seqNo` (the lock serializes them)
  - Open with `openingDeposit` posts `seqNo=1` ledger row with `idempotencyKey` equal to open request's key, and emits BOTH `account.opened` + `account.credited` with consecutive `aggregateSeqNo` (1, 2)
  - Open replay with same key + same body → no duplicate account, no duplicate ledger row, no duplicate events
  - Ledger-level UNIQUE backstop: simulate a faulty system-actor inserting two rows with the same `(account_id, idempotency_key)` → second fails the constraint, mapped to a clear error
- [ ] 7.3 BDD: "Customer deposits money and sees updated balance"

## 8. Build & verify

- [ ] 8.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 8.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 8.3 `./gradlew :services:account-service:test`
- [ ] 8.4 `./gradlew :services:account-service:buildHealth` clean
- [ ] 8.5 `scripts/lint.sh` clean
- [ ] 8.6 `helm lint services/account-service/deploy/helm/account-service`

## 9. OpenSpec finalization

- [ ] 9.1 `openspec status --change "add-credit-account"` reports all artifacts done
- [ ] 9.2 After implementation and merge, run `/opsx:archive add-credit-account`
