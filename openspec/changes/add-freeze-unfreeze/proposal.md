## Why

After [add-open-account](../add-open-account/), accounts can be created but not put on hold. This change adds `POST /api/v1/accounts/{id}/freeze` and `POST /api/v1/accounts/{id}/unfreeze` — the operational toggle for suspending an account (suspected fraud, court order, KYC incomplete, etc.) without closing it. Frozen accounts will block debits and allow credits once [add-debit-account](../add-debit-account/) and [add-credit-account](../add-credit-account/) land, but the lifecycle bookkeeping lands here.

Freeze + unfreeze are paired because they're the same conceptual toggle.

## What Changes

- New endpoints: `POST /api/v1/accounts/{id}/freeze` and `POST /api/v1/accounts/{id}/unfreeze`, both requiring `Idempotency-Key` and `X-Principal` and a `reason` body field from the enum `{SUSPECTED_FRAUD, COURT_ORDER, KYC_INCOMPLETE, OPERATIONAL, OTHER}`.
- Freeze transitions `OPEN → FROZEN`; rejected on `FROZEN` (already frozen — but idempotency replay returns cached `200`) or `CLOSED` (terminal). Unfreeze transitions `FROZEN → OPEN`; rejected on `OPEN` or `CLOSED`.
- New event types: `account.frozen`, `account.unfrozen` plug into the outbox catalog established by [add-open-account](../add-open-account/).
- Concurrency lock from [add-open-account](../add-open-account/) D5 reused (no new infrastructure).
- Idempotency from [add-open-account](../add-open-account/) reused.
- New `FreezeReason` enum.

## Capabilities

### Modified Capabilities

- `account-management`: adds Freeze + Unfreeze requirements; extends the Lifecycle-transitions requirement with `OPEN ⇄ FROZEN`.
- `outbox-events`: extends the event-types catalog with `account.frozen` and `account.unfrozen`.

## Impact

- **Depends on** [add-open-account](../add-open-account/) (lock, idempotency, outbox, X-Principal, account row).
- **No DB migration** — uses the `status` column already in `account` from [add-list-accounts](../add-list-accounts/) D1.
- **No libs additions**.
- **No Helm chart changes**.
- **New feature packages**: `freezeaccount/`, `unfreezeaccount/`.
