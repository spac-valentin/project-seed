## Why

After credit, debit, and reversal land, the ledger has real history but customers and operators have no way to read it endpoint-side. This change adds `GET /api/v1/accounts/{id}/entries` — the statement endpoint. It introduces cursor pagination (the only place in the service where `Pageable` is *not* used) because page-number pagination on a growing append-only stream produces duplicates and skips.

## What Changes

- New endpoint `GET /api/v1/accounts/{id}/entries` returning ledger entries newest-first using opaque cursor pagination keyed on `seqNo`.
- Query parameters: `cursor` (opaque base64 `{seq:<long>}`), `limit` (default `50`, max `200`, clamped), `type` (repeatable; one of `CREDIT | DEBIT | REVERSAL | INTEREST`), `from` (inclusive `Instant`), `to` (exclusive `Instant`).
- Response: `{entries: [LedgerEntryResponse], nextCursor: string | null}`.
- Cursor encodes ONLY `seqNo`. Filters (`type`, `from`, `to`) are NOT carried in the cursor; clients MUST repeat the filter set on each page.
- New ADR `docs/adr/0003-cursor-pagination-for-ledger-endpoints.md` documenting the carve-out from the [.claude/rules/controllers.md](../../../.claude/rules/controllers.md) pagination convention.

## Capabilities

### Modified Capabilities

- `ledger`: adds List ledger entries (statement) requirement.

## Impact

- **Depends on** [add-credit-account](../add-credit-account/) (ledger table, `(account_id, posted_at DESC)` index already in place).
- **No new Flyway migration**.
- **No new libs**.
- **No Helm chart changes**.
- **New ADR**: `docs/adr/0003-cursor-pagination-for-ledger-endpoints.md`; update `docs/conventions/CONVENTIONS.md` ADR table.
- **New feature package**: `listentries/`.
- **No event emissions** — read-only endpoint.
