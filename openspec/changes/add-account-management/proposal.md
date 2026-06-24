## Why

`account-service` needs an account aggregate — the entity that customers can open, get, list, freeze, unfreeze, close, and PATCH. Without it, every later capability (ledger, overdraft interest, reconciliation) has nothing to reference. This change establishes the account row, its lifecycle, and the metadata endpoints. No money moves yet — credit/debit/reversal arrive with [add-ledger](../add-ledger/).

## What Changes

- REST API under `/api/v1/accounts` covering: open, get, list (`Pageable`), close, freeze, unfreeze, and PATCH (`overdraftLimit`, `displayName`).
- `account` table owning `id`, `customer_id`, `currency`, `display_name`, `status`, `balance_minor` (cached), `overdraft_limit_minor`, `next_event_seq` (per-account event sequence used by [add-outbox-events](../add-outbox-events/)), `opened_at`, `closed_at`, `version`.
- Account lifecycle: `OPEN ⇄ FROZEN`, `OPEN → CLOSED`, `FROZEN → CLOSED`. Freeze permits credits, blocks debits. Close requires `balance_minor == 0`.
- Single-currency-per-account (immutable, ISO-4217). Storage uses `BIGINT` minor units; wire shape is `{"amount":"100.00","currency":"EUR"}`.
- Per-account configurable `overdraft_limit_minor` settable at open and modifiable via PATCH. Lowering below `|min(0, balance_minor)|` rejected as `OVERDRAFT_LOWER_THAN_USED`.
- PATCH scope locked to `overdraftLimitMinor` + `displayName`; unknown fields rejected as `UNSUPPORTED_PATCH_FIELDS`; no-op PATCH records idempotency but emits no event.
- Trust upstream `X-Principal` header for actor identity; no authn/authz in this service in v1.
- Stub `CustomerPort` returning "valid" for v1.
- Pessimistic `SELECT … FOR UPDATE` on the account row for every mutation; `lock_timeout = 5s`; 503 `RESOURCE_BUSY` with `Retry-After: 1` on timeout.
- Account lifecycle events plug into the contract defined in [add-outbox-events](../add-outbox-events/): `account.opened`, `account.frozen`, `account.unfrozen`, `account.closed`, `account.overdraft_limit_changed`, `account.display_name_changed`.
- Mutations wrapped by the idempotency guard from [add-idempotency](../add-idempotency/).

## Capabilities

### New Capabilities

- `account-management`: account aggregate lifecycle and metadata — open, get, list, freeze/unfreeze, close, PATCH (`overdraftLimit`, `displayName`); single immutable currency invariant; lifecycle transition rules; close-with-zero-balance rule; pessimistic concurrency lock; lifecycle event emission via the outbox contract.

## Impact

- **New module** under `services/account-service/{openaccount, getaccount, listaccounts, freezeaccount, unfreezeaccount, closeaccount, patchaccount}/`.
- **New shared additions** likely: `Money` value object (single-currency, minor-units) and a `Currency` value type if reused later — otherwise the type lives in `services/account-service/model/`.
- **Depends on** [add-idempotency](../add-idempotency/) (the guard wraps every mutating endpoint) and [add-outbox-events](../add-outbox-events/) (lifecycle events plug into the outbox).
- **New Flyway migration** `V00x__account.sql` (numbering coordinated with prior changes).
- **New libs.versions.toml entries**: `spring-boot-starter-data-jpa`, `flyway-core`.
- **New Micrometer metrics**: none specific to account-management beyond what shared kernel and idempotency provide; counters per-mutation arrive with [add-ledger](../add-ledger/).
- **APIs**: net-new REST surface under `/api/v1/accounts`; OpenAPI auto-published.
