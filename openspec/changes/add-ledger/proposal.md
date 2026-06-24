## Why

`account-service` exposes the account aggregate after [add-account-management](../add-account-management/), but no money moves yet. This change introduces the append-only ledger — the source of truth for every monetary state change — plus credit, debit, reversal, and statement (cursor-paginated entry list) endpoints. Banking correctness is non-negotiable: every money movement must be atomic, durable, immutable, idempotent, and replayable.

## What Changes

- Append-only `ledger_entry` table as the source of truth; cached `balance_minor` on `account` updated in the same transaction under the pessimistic lock established by [add-account-management](../add-account-management/).
- Per-account monotonic `seq_no` assigned inside the locked critical section — drives deterministic statement ordering, cursor pagination, and the reconciliation chain check ([add-reconciliation](../add-reconciliation/)).
- `effective_overdraft_limit_minor` column captured at insert time so the DB `CHECK` constraint is row-local; `CHECK (type IN ('REVERSAL', 'INTEREST') OR balance_after_minor >= -effective_overdraft_limit_minor)` carves out reversal/interest per the "corrections win" policy.
- Ledger-level `UNIQUE (account_id, idempotency_key) WHERE idempotency_key IS NOT NULL` backstop against duplicate inserts even if the idempotency-record check from [add-idempotency](../add-idempotency/) is bypassed.
- REST endpoints: `POST /accounts/{id}/credit`, `POST /accounts/{id}/debit`, `POST /accounts/{id}/reversal`, `GET /accounts/{id}/entries` (cursor pagination keyed on `seqNo`).
- Reversal posts an immutable counter-entry of `type = REVERSAL` referencing the original via `correlation_id`; `UNIQUE (correlation_id) WHERE type='REVERSAL'` prevents double-reversal at the DB; the JDBC adapter maps the violation to `409 ALREADY_REVERSED` (same code as the application-layer guard).
- Reversal that would breach the overdraft is **allowed** (correction wins) and additionally emits `account.reversal_overdraft_breach`. Reversal on `CLOSED` is allowed and additionally emits `account.closed_with_residual` when the resulting balance is non-zero (operator workflow tracked in deferred notes).
- Service-level configurable per-op caps `max_single_credit_minor`, `max_single_debit_minor` (default ~1,000,000 EUR-equivalent each) reject fat-finger before a real anti-fraud component lands.
- Money events (`account.credited`, `account.debited`, `account.reversed`, `account.reversal_overdraft_breach`, `account.closed_with_residual`) plug into the outbox contract from [add-outbox-events](../add-outbox-events/).
- New ADR documenting cursor pagination for ledger endpoints (deliberate divergence from the `Pageable` convention in [CODING.md](../../../docs/conventions/CODING.md#pagination)).

## Capabilities

### New Capabilities

- `ledger`: append-only ledger entries, per-account monotonic `seqNo`, immutable rows, credit/debit/reversal operations, cached-balance maintenance under the pessimistic lock, DB-level non-negative-balance backstop with carve-out for REVERSAL/INTEREST, ledger-entry read with cursor pagination, `correlation_id` semantics for reversals, `effective_overdraft_limit_minor` row-local capture.

## Impact

- **New feature packages** under `services/account-service/{creditaccount, debitaccount, reverseentry, listentries}/`.
- **Depends on** [add-account-management](../add-account-management/) (account row and lock), [add-idempotency](../add-idempotency/) (mutations wrap the guard), [add-outbox-events](../add-outbox-events/) (event emission).
- **Extends** [add-account-management](../add-account-management/)'s `OpenAccountService` to support `openingDeposit`: post a `seqNo=1` CREDIT in the same TX as the account insert; the CREDIT row carries the open request's `Idempotency-Key`; emit BOTH `account.opened` (`aggregateSeqNo=1`) and `account.credited` (`aggregateSeqNo=2`).
- **New Flyway migration** `V00x__ledger_entry.sql`.
- **New ADR** `docs/adr/0003-cursor-pagination-for-ledger-endpoints.md` (cursor pagination carve-out).
- **New Micrometer metrics**: `account.credit.count`, `account.debit.count`, `account.reversal.count` (counters; tags `currency`, `outcome`).
- **APIs**: net-new endpoints under `/api/v1/accounts/{id}/{credit,debit,reversal,entries}` plus the `openingDeposit` extension on `POST /api/v1/accounts`.
