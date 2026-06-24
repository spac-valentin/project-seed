> This change introduces the append-only ledger and the money-movement endpoints (credit, debit, reversal) plus the cursor-paginated statement endpoint. Also extends `OpenAccountService` from `add-account-management` to handle `openingDeposit` end-to-end.

## 1. Schema

- [ ] 1.1 Flyway `V00x__ledger_entry.sql`: columns per `ledger` spec including `effective_overdraft_limit_minor BIGINT NOT NULL` (copy of the account's `overdraft_limit_minor` captured at insert time so the CHECK constraint is row-local); `PRIMARY KEY (account_id, seq_no)` (composite, account-first per design D9 rationale — do not change without revisiting D2 and reconciliation); partial `UNIQUE(account_id, idempotency_key) WHERE idempotency_key IS NOT NULL`; partial `UNIQUE(correlation_id) WHERE type = 'REVERSAL'`; `INDEX(account_id, posted_at DESC)`; FK to `account(id)`; `CHECK (type IN ('REVERSAL', 'INTEREST') OR balance_after_minor >= -effective_overdraft_limit_minor)` — REVERSAL and INTEREST rows bypass the constraint per design D3/D5

## 2. Domain + persistence

- [ ] 2.1 Add domain entity `LedgerEntry` (record), enum `LedgerEntryType { CREDIT, DEBIT, REVERSAL, INTEREST }`
- [ ] 2.2 Define `LedgerPersistencePort`: `insert(entry)` (entry carries `effective_overdraft_limit_minor` captured from the locked account snapshot), `findById`, `findByAccountAndIdempotencyKey`, `nextSeqNo(accountId)` invoked inside the locked critical section
- [ ] 2.3 `LedgerEntryJdbcAdapter` using `JdbcClient` (raw SQL chosen per design D9). The adapter MUST catch the partial `UNIQUE(correlation_id) WHERE type='REVERSAL'` constraint violation and surface it as a domain-typed exception so the controller can map to `409 ALREADY_REVERSED`
- [ ] 2.4 Add error-codes (extend `add-account-management` shared kernel): `InsufficientFundsException`, `AlreadyReversedException`, `InvalidAmountException`, `OverLimitException`

## 3. ADR

- [ ] 3.1 Author `docs/adr/0003-cursor-pagination-for-ledger-endpoints.md` via `adr-new` documenting design D6
- [ ] 3.2 Verify `docs/conventions/CONVENTIONS.md` ADR table includes ADR-0003

## 4. Credit (and openingDeposit support)

- [ ] 4.1 Add service-level config `account-service.limits.max-single-credit-minor` (default `100_000_000`)
- [ ] 4.2 `creditaccount/` feature package: `CreditAccountService`, `CreditAccountController` (`POST /api/v1/accounts/{id}/credit`), `CreditRequest`, `LedgerEntryResponse`, mapper
  - Wraps with idempotency guard
  - Uses `findByIdForUpdate` on account (also returns next `aggregateSeqNo`)
  - Rejects `CLOSED` (409 `ACCOUNT_CLOSED`); allowed on `OPEN` and `FROZEN`
  - Validates currency match, positive amount, decimal scale, per-op cap (`OVER_LIMIT`)
  - Computes `seqNo = nextSeqNo(accountId)`, inserts `CREDIT` row with `effective_overdraft_limit_minor` copied from the locked account, updates cached balance, emits `account.credited` event with the assigned `aggregateSeqNo` (event payload also carries the ledger row's `seqNo`) — all in one TX
  - Records `actorId` from `PrincipalContext`
- [ ] 4.3 Extend `OpenAccountService` (from `add-account-management`) to accept `openingDeposit` end-to-end: if present, post the first `CREDIT` ledger row with `seqNo=1` and `idempotencyKey = <open-request's Idempotency-Key>` in the same TX as the account insert; emit BOTH `account.opened` (`aggregateSeqNo=1`) AND `account.credited` (`aggregateSeqNo=2`). Remove the "rejected" stub error from `add-account-management`'s open task
- [ ] 4.4 `account.credit.count` counter (tags: `currency`, `outcome`)
- [ ] 4.5 OpenAPI annotations + examples; surface the 24-hour idempotency-key retry contract
- [ ] 4.6 Unit tests for `CreditAccountService` with mocked ports, including `effective_overdraft_limit_minor` propagation
- [ ] 4.7 Integration tests: credit on open → ledger row + cached balance match + `account.credited` event; credit on frozen → allowed; credit on closed → 409 `ACCOUNT_CLOSED`; non-positive amount → 422 `INVALID_AMOUNT`; wrong decimal scale → 422 `INVALID_AMOUNT`; currency mismatch → 422 `CURRENCY_MISMATCH`; over cap → 422 `OVER_LIMIT`; idempotent replay; opening deposit at open posts `seqNo=1` with the open request's idempotency-key and emits BOTH `account.opened` and `account.credited` with consecutive `aggregateSeqNo` (1, 2)
- [ ] 4.8 BDD: "Customer deposits money and sees updated balance"

## 5. Debit

- [ ] 5.1 Add service-level config `account-service.limits.max-single-debit-minor` (default `100_000_000`)
- [ ] 5.2 `debitaccount/` feature package: `DebitAccountService`, `DebitAccountController` (`POST /api/v1/accounts/{id}/debit`)
  - Wraps with idempotency guard
  - Uses `findByIdForUpdate`
  - Rejects `FROZEN` (409 `ACCOUNT_FROZEN`) and `CLOSED` (409 `ACCOUNT_CLOSED`)
  - Validates currency match, positive amount, decimal scale, per-op cap
  - Computes prospective `balanceAfterMinor`; if `< -overdraftLimitMinor` → 409 `INSUFFICIENT_FUNDS`
  - Inserts `DEBIT` row with `effective_overdraft_limit_minor` snapshot, updates cached balance, emits `account.debited` — same TX
- [ ] 5.3 `account.debit.count` counter (tags: `currency`, `outcome`)
- [ ] 5.4 OpenAPI annotations + examples
- [ ] 5.5 Unit tests
- [ ] 5.6 Integration tests: debit within balance; debit using overdraft (within limit); debit exceeding overdraft → 409 `INSUFFICIENT_FUNDS`; debit on frozen → 409 `ACCOUNT_FROZEN`; debit on closed → 409 `ACCOUNT_CLOSED`; over cap → 422 `OVER_LIMIT`; idempotent replay; concurrent debit×2 of full balance — exactly one succeeds, the loser receives 503 `RESOURCE_BUSY` (with `Retry-After: 1`) if `lock_timeout` fires or 409 `INSUFFICIENT_FUNDS` if it acquires the lock second
- [ ] 5.7 BDD: "Customer withdraws money" and "Customer is denied withdrawal beyond overdraft"

## 6. Reversal

- [ ] 6.1 `reverseentry/` feature package: `ReverseEntryService`, `ReverseEntryController` (`POST /api/v1/accounts/{id}/reversal`)
  - Wraps with idempotency guard
  - Uses `findByIdForUpdate`
  - Loads `original` by id; rejects if `original.type == REVERSAL` → 409 `ALREADY_REVERSED` (application-layer guard)
  - Inserts new `REVERSAL` row with `signedAmount = -original.signedAmount`, `correlationId = original.id`. REVERSAL rows bypass the CHECK constraint per design D3 carve-out
  - JDBC adapter (2.3) catches the `UNIQUE(correlation_id) WHERE type=REVERSAL` violation and the application MUST map it to `409 ALREADY_REVERSED` — same code as the application-layer guard for consistent semantics
  - Allowed across all statuses (including `CLOSED`); on CLOSED with non-zero post-reversal balance, additionally emits `account.closed_with_residual`
  - If new `balanceAfterMinor < -overdraftLimitMinor`: still posts the row and additionally enqueues `account.reversal_overdraft_breach` warning event
  - The reversal request's `Idempotency-Key` lands on the row's `idempotencyKey`
- [ ] 6.2 `account.reversal.count` counter (tag: `outcome`)
- [ ] 6.3 OpenAPI annotations + examples
- [ ] 6.4 Unit tests
- [ ] 6.5 Integration tests: reverse a credit (balance + ledger + event); reverse a debit; double reversal (same Idempotency-Key) → 409 via idempotency replay; double reversal (different Idempotency-Keys, same `originalEntryId`) → 409 via DB unique-constraint mapping; reversal of a reversal → 409 `ALREADY_REVERSED`; reversal on closed account with zero residual (only `account.reversed`); reversal on closed account with non-zero residual → `account.reversed` AND `account.closed_with_residual`; reversal that breaches overdraft → succeeds + `account.reversal_overdraft_breach`; idempotent reversal replay

## 7. List ledger entries (statement)

- [ ] 7.1 Add `Cursor` codec: `Cursor.encode(long seqNo)` / `Cursor.decode(String)` returning `Optional<Long>`; base64-encoded JSON `{seq:<long>}`; rejects malformed input with `400`. Cursor encodes ONLY `seqNo` — filters are deliberately NOT part of the cursor
- [ ] 7.2 Extend `LedgerPersistencePort` with `listEntries(accountId, cursor, limit, types, from, to)` returning entries in `seqNo DESC` order
- [ ] 7.3 Adapter SQL: `WHERE account_id = ? AND (cursor IS NULL OR seq_no < cursor) AND (types matches) AND (posted_at filters) ORDER BY seq_no DESC LIMIT ?`
- [ ] 7.4 `listentries/` feature package: `ListLedgerEntriesService`, `ListLedgerEntriesController` (`GET /api/v1/accounts/{id}/entries`), `LedgerEntriesResponse(entries, nextCursor)`
  - `limit` default `50`, max `200` (clamped)
  - Optional `type` (repeatable), `from` (inclusive `Instant`), `to` (exclusive `Instant`)
- [ ] 7.5 OpenAPI annotations + examples showing cursor pagination AND a clear note that filters MUST be repeated on every subsequent page request — the cursor does not carry them
- [ ] 7.6 Unit tests for `Cursor` codec and the service
- [ ] 7.7 Integration tests: first page returns newest 50; cursor pagination stable under concurrent writes (no skips, no dups); `type` filter excludes other types within a page; `limit` clamped at 200; invalid cursor → 400; filter NOT carried across cursor (page 2 without the filter returns all types)

## 8. Build & verify

- [ ] 8.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 8.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 8.3 `./gradlew :services:account-service:test`
- [ ] 8.4 `./gradlew :services:account-service:buildHealth` clean
- [ ] 8.5 `scripts/lint.sh` clean
- [ ] 8.6 `helm lint services/account-service/deploy/helm/account-service` still passes

## 9. OpenSpec finalization

- [ ] 9.1 `openspec status --change "add-ledger"` reports all artifacts done
- [ ] 9.2 After implementation and merge, run `/opsx:archive add-ledger`
