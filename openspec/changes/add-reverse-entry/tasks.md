## 0. Skeleton

- [ ] 0.1 `reverseentry/` feature package: stub `ReverseEntryService`, stub `ReverseEntryController` (`POST /api/v1/accounts/{id}/reversal`), `ReversalRequest(UUID originalEntryId, String reason)` record, `LedgerEntryResponse` record (reuse from `add-credit-account` if exists)
- [ ] 0.2 Add `AlreadyReversedException` class (body deferred)
- [ ] 0.3 Wire `ReverseEntryService` bean in config

## A. Domain model

- [ ] A.1 Extend the sealed `AccountEvent` catalog with `account.reversed`, `account.reversal_overdraft_breach`, `account.closed_with_residual`
- [ ] A.2 Flesh out `AlreadyReversedException` → 409 `ALREADY_REVERSED` mapping in `GlobalExceptionHandler`

## B. Persistence & messaging

- [ ] B.1 In `LedgerEntryJdbcAdapter` (from `add-credit-account`): catch the partial `UNIQUE(correlation_id) WHERE type='REVERSAL'` constraint violation and surface a typed `DuplicateReversalException` that maps to `409 ALREADY_REVERSED`

## C. Services

- [ ] C.1 Implement `ReverseEntryService`:
  - Idempotency guard
  - `findByIdForUpdate` on account
  - Load `original` ledger entry by `originalEntryId`; verify it belongs to `{id}` (else 404 `LEDGER_ENTRY_NOT_FOUND`)
  - If `original.type == REVERSAL` → 409 `ALREADY_REVERSED` (app-layer guard)
  - Compute new row: `signedAmount = -original.signedAmount`, `correlationId = original.id`, `seqNo = nextSeqNo(accountId)`, `effective_overdraft_limit_minor` copied from current account
  - Insert; on DB unique-constraint violation map to 409 `ALREADY_REVERSED`
  - Update `account.balance_minor` to `balanceAfter` (may be very negative)
  - Emit `account.reversed` event (always)
  - If `balanceAfter < -overdraftLimitMinor` → additionally emit `account.reversal_overdraft_breach` (with the next consecutive `aggregateSeqNo`)
  - If `account.status == CLOSED` AND `balanceAfter != 0` → additionally emit `account.closed_with_residual` (next consecutive `aggregateSeqNo`)
- [ ] C.2 Unit tests for `ReverseEntryService` with mocked ports

## D. Controllers & DTOs

- [ ] D.1 Finalize `ReverseEntryController` wiring and response mapping
- [ ] D.2 `account.reversal.count` counter (tag: `outcome`)
- [ ] D.3 OpenAPI annotations + examples; surface 24h idempotency contract
- [ ] D.4 Integration tests:
  - Reverse a CREDIT → balance decreases, ledger row + `account.reversed` event
  - Reverse a DEBIT → balance increases
  - Double reversal (same idem-key) → cached response via idempotency replay
  - Double reversal (different idem-keys, same `originalEntryId`) → 409 `ALREADY_REVERSED` via DB unique-constraint mapping
  - Reverse a reversal → 409 `ALREADY_REVERSED` via app-layer guard
  - Reverse non-existent entry → 404 `LEDGER_ENTRY_NOT_FOUND`
  - Reverse an entry that belongs to a different account → 404 `LEDGER_ENTRY_NOT_FOUND`
  - Reversal on `CLOSED` with zero residual → 200 + only `account.reversed`
  - Reversal on `CLOSED` with non-zero residual → 200 + `account.reversed` + `account.closed_with_residual` (consecutive `aggregateSeqNo`)
  - Reversal that breaches overdraft → 200 + `account.reversed` + `account.reversal_overdraft_breach`
  - Reversal on closed AND breaches overdraft → 200 + all three events in consecutive `aggregateSeqNo` order
  - Idempotent replay returns cached response with no new events

## E. Cross-cutting

- [ ] E.1 Extend `docs/runbooks/account-service-on-call.md` with: how to triage `account.reversal_overdraft_breach` (investigate the original entry that caused the breach); how to triage `account.closed_with_residual` (manual settlement workflow per deferred §16)

## Build & verify

- [ ] V.1 `./gradlew :services:account-service:spotlessApply`
- [ ] V.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] V.3 `./gradlew :services:account-service:test`
- [ ] V.4 `scripts/lint.sh` clean
- [ ] V.5 `helm lint services/account-service/deploy/helm/account-service`

## OpenSpec finalization

- [ ] F.1 `openspec status --change "add-reverse-entry"` reports all artifacts done
- [ ] F.2 After implementation and merge, run `/opsx:archive add-reverse-entry`
