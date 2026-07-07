## 0. Skeleton

- [ ] 0.1 `patchaccount/` feature package: stub `PatchAccountService`, stub `PatchAccountController` (`PATCH /api/v1/accounts/{id}` accepting `application/merge-patch+json`)
- [ ] 0.2 Define `PatchAccountRequest(Optional<Long> overdraftLimitMinor, Optional<String> displayName)` record
- [ ] 0.3 Add error types: `UnsupportedPatchFieldsException`, `InvalidDisplayNameException`, `OverdraftLowerThanUsedException` (bodies deferred)
- [ ] 0.4 Wire `PatchAccountService` bean in config

## A. Domain model

- [ ] A.1 Extend the sealed `AccountEvent` catalog with `account.overdraft_limit_changed` and `account.display_name_changed`
- [ ] A.2 Flesh out exception mappings: `UnsupportedPatchFieldsException` → 422 `UNSUPPORTED_PATCH_FIELDS`, `InvalidDisplayNameException` → 422 `INVALID_DISPLAY_NAME`, `OverdraftLowerThanUsedException` → 422 `OVERDRAFT_LOWER_THAN_USED`
- [ ] A.3 `AccountClosedException` (→ 409 `ACCOUNT_CLOSED`) — reuse for PATCH-on-closed; also used by debit/credit later

## B. Persistence & messaging

No new persistence or messaging adapters needed — reuses existing ports and outbox.

## C. Services

- [ ] C.1 Implement `PatchAccountService`:
  - Idempotency guard
  - `findByIdForUpdate` (lock + return `aggregateSeqNo` if needed)
  - Reject if `status == CLOSED` → 409 `ACCOUNT_CLOSED`
  - If `displayName` present and empty → 422 `INVALID_DISPLAY_NAME`
  - If `overdraftLimitMinor` present and `newLimit < |min(0, balanceMinor)|` → 422 `OVERDRAFT_LOWER_THAN_USED`
  - Compute changes: only fields whose new value differs from current value
  - If no changes: skip persistence and outbox emit; return 200 OK with unchanged resource
  - Else: save updated row; enqueue events per changed field (each gets its own `aggregateSeqNo` if multiple)
- [ ] C.2 Unit tests covering each field combination, including unknown-field rejection and no-op behavior

## D. Controllers & DTOs

- [ ] D.1 Finalize `PatchAccountController`: Jackson configured to fail-on-unknown-properties for this DTO (or pre-parse the JSON to a tree and reject keys not in `{overdraftLimitMinor, displayName}` before binding)
- [ ] D.2 OpenAPI annotations + examples; document RFC 7396 content type; surface 24h idempotency contract
- [ ] D.3 Integration tests:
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

## Build & verify

- [ ] V.1 `./gradlew :services:account-service:spotlessApply`
- [ ] V.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] V.3 `./gradlew :services:account-service:test`
- [ ] V.4 `scripts/lint.sh` clean
- [ ] V.5 `helm lint services/account-service/deploy/helm/account-service`

## OpenSpec finalization

- [ ] F.1 `openspec status --change "add-patch-account"` reports all artifacts done
- [ ] F.2 After implementation and merge, run `/opsx:archive add-patch-account`
