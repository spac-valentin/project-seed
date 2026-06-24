## Why

After the lifecycle endpoints, the account row has structured state but no way to update its tunable fields — `overdraftLimitMinor` (operational policy: how much overdraft an account is allowed) and `displayName` (cosmetic). This change adds `PATCH /api/v1/accounts/{id}` with RFC 7396 merge-patch semantics, scoped tightly to those two fields and with strict rejection of unknown JSON keys to keep the surface predictable.

## What Changes

- New endpoint `PATCH /api/v1/accounts/{id}` accepting `application/merge-patch+json` (RFC 7396) with patchable fields `overdraftLimitMinor` and `displayName` only.
- Requires `Idempotency-Key` and `X-Principal`.
- `null` on a patch field means "no change"; an empty `displayName` is rejected as `INVALID_DISPLAY_NAME`.
- Lowering `overdraftLimitMinor` below `|min(0, balanceMinor)|` rejected as `OVERDRAFT_LOWER_THAN_USED` (vacuous until [add-debit-account](../add-debit-account/) creates negative balances, but enforced from day one).
- Unknown JSON keys → `422 UNSUPPORTED_PATCH_FIELDS` (RFC 7396's "ignore unknown" intentionally overridden in favor of strict banking conservatism).
- A PATCH that doesn't change any field still creates an idempotency record (so retries return the cached response) but emits no outbox event.
- Two new event types `account.overdraft_limit_changed`, `account.display_name_changed` plug into the outbox catalog. Only emitted for fields whose value actually changes.
- Allowed on `OPEN` and `FROZEN`; rejected on `CLOSED` with `409 ACCOUNT_CLOSED`.

## Capabilities

### Modified Capabilities

- `account-management`: adds PATCH requirement.
- `outbox-events`: extends event-types catalog with `account.overdraft_limit_changed` and `account.display_name_changed`.

## Impact

- **Depends on** [add-open-account](../add-open-account/) (idempotency, lock, outbox, X-Principal), [add-list-accounts](../add-list-accounts/) (account row).
- **No DB migration**.
- **No libs additions**.
- **No Helm chart changes**.
- **New feature package**: `patchaccount/`.
- **New error types**: `UnsupportedPatchFieldsException`, `InvalidDisplayNameException`, `OverdraftLowerThanUsedException`.
