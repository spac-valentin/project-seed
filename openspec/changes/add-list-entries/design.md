## Context

The ledger is the project's first append-only growing stream. Reading it with `Pageable` produces wrong results under concurrent writes:
- A page-2 request reads "skip 50, take 50" against a moving target — new entries inserted between page-1 and page-2 shift everything by N positions.
- Consumers see entries duplicated (rows that moved from page 2 to page 3 between requests appear in both) or skipped (rows that moved from page 1 to page 2 disappear).

Cursor pagination keyed on `seq_no` (the per-account ledger-chain sequence from [add-credit-account](../add-credit-account/) D2) fixes this: each page asks for "rows with `seq_no < cursor`", which is stable regardless of new inserts.

This is the only endpoint in the service that diverges from the `Pageable` convention; the carve-out gets its own ADR.

## Goals / Non-Goals

**Goals**
- Stable pagination under concurrent writes.
- Filter support (`type`, `from`, `to`) without complicating the cursor.
- Bounded page size (default 50, max 200) to limit response size.

**Non-Goals**
- Bi-directional pagination (only newest-first). If a customer wants oldest-first, they walk the cursor to the end.
- Filters baked into the cursor (the cursor is intentionally simple — client repeats filters).
- Server-side filter state (no session, no cookies).

## Decisions

### D1. Opaque base64 cursor encoding `{seq:<long>}`

Cursor body is JSON `{"seq": <long>}` base64-encoded. The shape is internal — the client treats it as an opaque string. Future versions can extend the JSON without breaking old clients (additive fields ignored on decode).

**Alternatives considered.** (a) Composite cursor `(posted_at, id)` — rejected: ugly, ties under nanosecond clock collisions. (b) Plain `?afterSeq=<long>` — rejected: clients shouldn't have to know `seqNo` semantics; opaque cursor lets the server evolve the scheme.

### D2. Cursor encodes ONLY `seqNo` — filters repeat per request

Filters (`type`, `from`, `to`) are NOT in the cursor. Clients MUST send the same filter set on each page. If they don't, the next page is well-defined — it's a fresh filtered scan from that cursor — but it does not represent a continuation of the original filtered stream.

**Why.** Keeps the cursor short and lets clients adjust filters mid-stream without re-decoding. Documented loudly in OpenAPI to avoid confusion.

### D3. Newest-first ordering

`ORDER BY seq_no DESC`. Pagination walks from highest `seqNo` to lowest. `nextCursor` encodes the seqNo of the last (lowest) entry on the current page; the next page reads `seq_no < cursor`.

### D4. Default limit 50, max 200

Matches the list-accounts defaults from [add-list-accounts](../add-list-accounts/) D2.

### D5. Invalid cursor → 400

Malformed base64, malformed JSON, missing `seq`, non-integer `seq` → `400 Bad Request` with `type=https://api.project-seed.dev/problems/invalid-cursor`.

### D6. ADR for the carve-out

`docs/adr/0003-cursor-pagination-for-ledger-endpoints.md` documents the deliberate divergence from [.claude/rules/controllers.md](../../../.claude/rules/controllers.md) (which mandates `Pageable`). The carve-out is **scoped** to ledger endpoints — list-accounts and any other future list endpoints stay on `Pageable`.

## Risks / Trade-offs

- **Filters not in cursor** confuses clients that expect a "continue this filtered query" semantic. *Mitigation*: OpenAPI description; client SDKs that wrap this endpoint should handle the filter repetition internally.

## Migration Plan

No schema changes (the `INDEX(account_id, posted_at DESC)` already exists from [add-credit-account](../add-credit-account/) D8 for filter-by-time queries).
