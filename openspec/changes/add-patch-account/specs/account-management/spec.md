## ADDED Requirements

### Requirement: PATCH account

The system SHALL expose `PATCH /api/v1/accounts/{id}` accepting `application/merge-patch+json` (RFC 7396) with the patchable fields `overdraftLimitMinor` and `displayName` only. All other fields are immutable. The endpoint requires `Idempotency-Key` and `X-Principal` headers.

- `null` on a patch field means "no change"; an empty string for `displayName` MUST be rejected as `422 INVALID_DISPLAY_NAME`.
- Lowering `overdraftLimitMinor` below the current overdraft used (i.e., below `|min(0, balanceMinor)|`) MUST be rejected as `422 OVERDRAFT_LOWER_THAN_USED`.
- JSON keys other than `overdraftLimitMinor` and `displayName` MUST be rejected with `422 UNSUPPORTED_PATCH_FIELDS` — RFC 7396's "ignore unknown" is intentionally overridden.
- PATCH on `CLOSED` accounts MUST be rejected with `409 ACCOUNT_CLOSED`.
- A PATCH that does not change any field value (e.g., `displayName` patched to its current value, or all patch fields `null`) MUST still create an idempotency record (so retries return the cached response) but MUST NOT emit any outbox event; the response is `200 OK` with the unchanged resource.
- For fields whose value actually changes, the system MUST emit `account.overdraft_limit_changed` and/or `account.display_name_changed` in the same transaction. Each emitted event gets its own `aggregateSeqNo` (monotonically increasing).
- The endpoint MUST be idempotent on `Idempotency-Key`.

#### Scenario: Raise overdraft limit

- **WHEN** the client patches `{"overdraftLimitMinor": 100000}` on an account whose current limit is `50000`
- **THEN** the account limit becomes `100000` and `account.overdraft_limit_changed` is enqueued with `previousLimit=50000`, `newLimit=100000`

#### Scenario: Lower overdraft below used amount

- **WHEN** the client patches `{"overdraftLimitMinor": 10000}` on an account whose `balanceMinor` is `-50000`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/overdraft-lower-than-used` and does not change the limit

#### Scenario: Change display name

- **WHEN** the client patches `{"displayName":"Vacation savings"}`
- **THEN** the account's `displayName` is updated and `account.display_name_changed` is enqueued

#### Scenario: Empty display name rejected

- **WHEN** the client patches `{"displayName":""}`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/invalid-display-name`

#### Scenario: Immutable field rejected

- **WHEN** the client patches `{"currency":"USD"}`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/unsupported-patch-fields` and does not modify the currency

#### Scenario: Unknown PATCH field rejected

- **WHEN** the client patches `{"displayName":"X","foo":"bar"}`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/unsupported-patch-fields` and does not modify the account

#### Scenario: Status field rejected

- **WHEN** the client patches `{"status":"FROZEN"}`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/unsupported-patch-fields`; status transitions go through dedicated endpoints

#### Scenario: No-op PATCH still idempotent, no event

- **WHEN** the client patches `{"displayName":"X"}` on an account whose current `displayName` is already `"X"`
- **THEN** the system returns `200 OK` with the unchanged resource, creates an idempotency record, and emits no outbox event

#### Scenario: PATCH on closed account

- **WHEN** the client patches `{"displayName":"new"}` on a `CLOSED` account
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/account-closed`

#### Scenario: Multiple field changes emit multiple events

- **WHEN** the client patches `{"overdraftLimitMinor":100000,"displayName":"Vacation savings"}` on an account where both fields differ from current values
- **THEN** both `account.overdraft_limit_changed` and `account.display_name_changed` events are enqueued with consecutive `aggregateSeqNo`
