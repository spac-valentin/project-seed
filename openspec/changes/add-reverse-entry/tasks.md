## 1. Domain + errors

- [ ] 1.1 Extend the sealed `AccountEvent` catalog with `account.reversed`, `account.reversal_overdraft_breach`, `account.closed_with_residual`
- [ ] 1.2 Add `AlreadyReversedException` (→ 409 `ALREADY_REVERSED`) to shared kernel
- [ ] 1.3 In `LedgerEntryJdbcAdapter` (from `add-credit-account`): catch the partial `UNIQUE(correlation_id) WHERE type='REVERSAL'` constraint violation and surface a typed `DuplicateReversalException` that maps to `409 ALREADY_REVERSED`

## 2. Reverse endpoint

- [ ] 2.1 `reverseentry/` feature package: `ReverseEntryService`, `ReverseEntryController` (`POST /api/v1/accounts/{id}/reversal`), `ReversalRequest(UUID originalEntryId, String reason)`, `LedgerEntryResponse`
- [ ] 2.2 Service flow:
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
- [ ] 2.3 `account.reversal.count` counter (tag: `outcome`)
- [ ] 2.4 OpenAPI annotations + examples; surface 24h idempotency contract

## 3. Tests

- [ ] 3.1 Unit tests for `ReverseEntryService` with mocked ports
- [ ] 3.2 Integration tests:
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

## 4. Runbook

- [ ] 4.1 Extend `docs/runbooks/account-service-on-call.md` with: how to triage `account.reversal_overdraft_breach` (investigate the original entry that caused the breach); how to triage `account.closed_with_residual` (manual settlement workflow per deferred §16)

## 5. Build & verify

- [ ] 5.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 5.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 5.3 `./gradlew :services:account-service:test`
- [ ] 5.4 `scripts/lint.sh` clean
- [ ] 5.5 `helm lint services/account-service/deploy/helm/account-service`

## 6. OpenSpec finalization

- [ ] 6.1 `openspec status --change "add-reverse-entry"` reports all artifacts done
- [ ] 6.2 After implementation and merge, run `/opsx:archive add-reverse-entry`
