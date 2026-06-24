## Why

Until now the account is a pure state machine — open, freeze, close, PATCH — without money. This change introduces the first money operation: `POST /api/v1/accounts/{id}/credit`. To do that safely it has to drag in the entire ledger capability — append-only `ledger_entry` table, per-account `seq_no`, `effective_overdraft_limit_minor` row-local CHECK with carve-outs, and the partial UNIQUE backstops — because the ledger is the source of truth and credit is just the first verb that writes to it. After this change, customers can deposit, and the `openingDeposit` field on `POST /api/v1/accounts` (stub-rejected until now) becomes fully supported.

## What Changes

### Endpoint

- New endpoint `POST /api/v1/accounts/{id}/credit` body `{amount: Money, reason?: string}`. Requires `Idempotency-Key` and `X-Principal`.
- Allowed on `OPEN` and `FROZEN`. Rejected on `CLOSED` with `409 ACCOUNT_CLOSED`.
- Amount validation: positive, decimal scale matching `currency.getDefaultFractionDigits()`, currency matching account's currency, ≤ `account-service.limits.max-single-credit-minor` (default `100_000_000`).
- Posts a `CREDIT` ledger entry with `seqNo = max+1`, computes new `balanceAfterMinor`, updates cached `account.balance_minor`, emits `account.credited` — all in one transaction.

### Ledger capability (new)

- `ledger_entry` table: `id`, `accountId`, `seqNo` (per-account ledger-chain sequence), `type` (`CREDIT | DEBIT | REVERSAL | INTEREST` — full enum reserved up-front), `signedAmountMinor` (long, signed), `currency`, `balanceAfterMinor`, `effectiveOverdraftLimitMinor` (captured at insert time so the CHECK is row-local), `correlationId` (nullable, only on REVERSAL), `idempotencyKey` (nullable), `actorId`, `postedAt`.
- `PRIMARY KEY (account_id, seq_no)` — composite, account-first, deliberate clustering.
- `CHECK (type IN ('REVERSAL', 'INTEREST') OR balance_after_minor >= -effective_overdraft_limit_minor)` — CREDIT/DEBIT bound by the limit; REVERSAL/INTEREST carved out (used by [add-reverse-entry](../add-reverse-entry/) and [add-overdraft-interest](../add-overdraft-interest/)).
- Partial `UNIQUE(account_id, idempotency_key) WHERE idempotency_key IS NOT NULL` — last-line backstop against duplicate ledger inserts even if the idempotency-record guard from [add-open-account](../add-open-account/) is bypassed.
- Partial `UNIQUE(correlation_id) WHERE type='REVERSAL'` — reserved for [add-reverse-entry](../add-reverse-entry/) but the index lands now.
- `INDEX(account_id, posted_at DESC)` for filtered statement queries by [add-list-entries](../add-list-entries/).

### Extension to `add-open-account`

- `openingDeposit` is now fully supported. When present:
  - Insert a `CREDIT` ledger entry with `seqNo=1` in the same TX as the account row.
  - The CREDIT row carries the open request's `Idempotency-Key` on its `idempotency_key` column (so a replay of the open never produces a second credit).
  - Emit BOTH `account.opened` (`aggregateSeqNo=1`) and `account.credited` (`aggregateSeqNo=2`).
- The stub-rejection from [add-open-account](../add-open-account/) §D12 is lifted.

### Limits + caps

- New service-level config `account-service.limits.max-single-credit-minor` (default `100_000_000` — equivalent of 1,000,000 EUR per op). Rejection code: `OVER_LIMIT`.

### Outbox catalog extension

- New event type `account.credited` plugs into the outbox catalog.

## Capabilities

### New Capabilities

- `ledger`: append-only entry table, per-account `seqNo`, cached-balance maintenance, CREDIT operation, the full type enum (CREDIT/DEBIT/REVERSAL/INTEREST), per-op caps, ledger-level idempotency backstop, `effective_overdraft_limit_minor` capture, CHECK with carve-outs.

### Modified Capabilities

- `account-management`: extends Open requirement to support `openingDeposit` end-to-end.
- `idempotency`: adds the ledger-level UNIQUE backstop requirement.
- `outbox-events`: extends catalog with `account.credited`.

## Impact

- **Depends on** [add-open-account](../add-open-account/) (idempotency, outbox, lock, X-Principal), [add-get-account](../add-get-account/) (`Money`, `Currency`).
- **New Flyway migration**: `V004__ledger_entry.sql`.
- **New module**: `creditaccount/`; ledger persistence under `persistence/ledger/`.
- **New error types**: `InvalidAmountException`, `CurrencyMismatchException`, `OverLimitException`, `AccountClosedException` (if not already present from `add-patch-account`).
- **New Micrometer metric**: `account.credit.count` (counter, tags `currency`, `outcome`).
- **No Helm chart changes**.
