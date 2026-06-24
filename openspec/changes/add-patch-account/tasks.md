## 1. Domain + exceptions

- [ ] 1.1 Extend the sealed `AccountEvent` catalog with `account.overdraft_limit_changed` and `account.display_name_changed`
- [ ] 1.2 Add error types: `UnsupportedPatchFieldsException` (→ 422 `UNSUPPORTED_PATCH_FIELDS`), `InvalidDisplayNameException` (→ 422 `INVALID_DISPLAY_NAME`), `OverdraftLowerThanUsedException` (→ 422 `OVERDRAFT_LOWER_THAN_USED`)
- [ ] 1.3 `AccountClosedException` (→ 409 `ACCOUNT_CLOSED`) — reuse for PATCH-on-closed; also used by debit/credit later

## 2. PATCH endpoint

- [ ] 2.1 `patchaccount/` feature package: `PatchAccountService`, `PatchAccountController` (`PATCH /api/v1/accounts/{id}`) accepting `application/merge-patch+json`
- [ ] 2.2 Define `PatchAccountRequest(Optional<Long> overdraftLimitMinor, Optional<String> displayName)` — Jackson is configured to fail-on-unknown-properties for this DTO (or pre-parse the JSON to a tree and reject keys not in `{overdraftLimitMinor, displayName}` before binding)
- [ ] 2.3 Service flow:
  - Idempotency guard
  - `findByIdForUpdate` (lock + return `aggregateSeqNo` if needed)
  - Reject if `status == CLOSED` → 409 `ACCOUNT_CLOSED`
  - If `displayName` present and empty → 422 `INVALID_DISPLAY_NAME`
  - If `overdraftLimitMinor` present and `newLimit < |min(0, balanceMinor)|` → 422 `OVERDRAFT_LOWER_THAN_USED`
  - Compute changes: only fields whose new value differs from current value
  - If no changes: skip persistence and outbox emit; return 200 OK with unchanged resource
  - Else: save updated row; enqueue events per changed field (each gets its own `aggregateSeqNo` if multiple)
- [ ] 2.4 OpenAPI annotations + examples; document RFC 7396 content type; surface 24h idempotency contract

## 3. Tests

- [ ] 3.1 Unit tests covering each field combination, including unknown-field rejection and no-op behavior
- [ ] 3.2 Integration tests:
  - Raise overdraft → 200 + `account.overdraft_limit_changed` event with `previousLimit`/`newLimit`
  - Change `displayName` → 200 + `account.display_name_changed` event
  - Change both → 200 + both events (two distinct `aggregateSeqNo` values, monotonically increasing)
  - Empty `displayName` → 422 `INVALID_DISPLAY_NAME`
  - PATCH `currency` → 422 `UNSUPPORTED_PATCH_FIELDS`
  - PATCH `{"foo":"bar"}` → 422 `UNSUPPORTED_PATCH_FIELDS`
  - PATCH `{"status":"FROZEN"}` → 422 `UNSUPPORTED_PATCH_FIELDS`
  - No-op PATCH (e.g. `{"displayName":"<current value>"}`) → 200 + idempotency record exists + zero new outbox rows
  - No-op PATCH replay → returns cached 200
  - PATCH on `CLOSED` → 409 `ACCOUNT_CLOSED`
  - Lower overdraft to amount below seeded `|balance_minor|` < 0 → 422 `OVERDRAFT_LOWER_THAN_USED`
  - Idempotent PATCH replay returns cached response

## 4. Build & verify

- [ ] 4.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 4.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 4.3 `./gradlew :services:account-service:test`
- [ ] 4.4 `scripts/lint.sh` clean
- [ ] 4.5 `helm lint services/account-service/deploy/helm/account-service`

## 5. OpenSpec finalization

- [ ] 5.1 `openspec status --change "add-patch-account"` reports all artifacts done
- [ ] 5.2 After implementation and merge, run `/opsx:archive add-patch-account`
