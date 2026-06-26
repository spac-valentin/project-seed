## ADDED Requirements

### Requirement: List ledger entries with cursor pagination

The system SHALL expose `GET /api/v1/accounts/{id}/entries` returning ledger entries newest-first using opaque cursor pagination keyed on `seqNo`. Supported query parameters: `cursor` (opaque base64-encoded JSON `{seq: <long>}`), `limit` (default `50`, max `200`, clamped server-side), `type` (repeatable; one of `CREDIT | DEBIT | REVERSAL | INTEREST`), `from` (inclusive `Instant`), `to` (exclusive `Instant`). The response MUST include `entries` (list of `LedgerEntryResponse` in `seqNo DESC` order) and `nextCursor` (string or `null` when the page is the last).

The `cursor` value encodes ONLY `{seq: <long>}` — filters (`type`, `from`, `to`) are NOT encoded in the cursor. Clients MUST repeat the same filter parameters on every subsequent page request; if a client requests page N+1 with a different filter set, the result is well-defined but represents a fresh filtered scan from that cursor, not a continuation of the original filtered stream.

Unknown account → `404 ACCOUNT_NOT_FOUND`. Malformed cursor → `400 INVALID_CURSOR`.

#### Scenario: First page

- **WHEN** the client requests `GET /accounts/{id}/entries?limit=50` for an account with 200 entries
- **THEN** the response contains the 50 most recent entries (highest `seqNo` first) and a non-null `nextCursor`

#### Scenario: Subsequent page is stable under writes

- **WHEN** new entries are appended between two paginated requests, the second request continues from the `nextCursor` of the first
- **THEN** the second response contains only entries with `seqNo` strictly less than the cursor's `seq`, never duplicating or skipping entries

#### Scenario: Final page

- **WHEN** the client paginates to the end of the entries
- **THEN** the final page's `nextCursor` is `null` and fewer than `limit` entries are returned

#### Scenario: Filter by type

- **WHEN** the client requests `?type=CREDIT&type=DEBIT`
- **THEN** the response excludes `REVERSAL` and `INTEREST` entries

#### Scenario: Limit clamped

- **WHEN** the client requests `?limit=10000`
- **THEN** the system returns at most `200` entries

#### Scenario: Filters not encoded in cursor

- **WHEN** the client requests page 1 with `?type=CREDIT&limit=50` and page 2 with the returned `nextCursor` but without `type=CREDIT`
- **THEN** the second response includes entries of all types from that cursor onward; the client is responsible for repeating `type=CREDIT` to preserve the filter

#### Scenario: Invalid cursor

- **WHEN** the client requests `?cursor=not-a-cursor`
- **THEN** the system returns `400 Bad Request` with `type=https://api.project-seed.dev/problems/invalid-cursor`

#### Scenario: Account not found

- **WHEN** the client requests entries for an unknown account id
- **THEN** the system returns `404 Not Found` with `type=https://api.project-seed.dev/problems/account-not-found`

#### Scenario: From/to time filters

- **WHEN** the client requests `?from=2026-06-01T00:00:00Z&to=2026-07-01T00:00:00Z`
- **THEN** the response includes only entries whose `posted_at` falls in `[from, to)`
