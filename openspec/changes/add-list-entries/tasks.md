## 0. Skeleton

- [ ] 0.1 Add `Cursor` codec class in `model/` — `encode` and `decode` method signatures, stubs
- [ ] 0.2 Add `InvalidCursorException` class (body deferred)
- [ ] 0.3 `listentries/` feature package: stub `ListLedgerEntriesService`, stub `ListLedgerEntriesController` (`GET /api/v1/accounts/{id}/entries`), `LedgerEntriesResponse(List<LedgerEntryResponse> entries, String nextCursor)` record
- [ ] 0.4 Wire `ListLedgerEntriesService` bean in config

## A. Domain model

- [ ] A.1 Author `docs/adr/0003-cursor-pagination-for-ledger-endpoints.md` via `adr-new` documenting design D6
- [ ] A.2 Update `docs/conventions/CONVENTIONS.md` ADR table to include ADR-0003
- [ ] A.3 Implement `Cursor` codec: `Cursor.encode(long seqNo): String` and `Cursor.decode(String): Optional<Long>` — Base64-encoded JSON `{"seq":<long>}`; malformed input → `InvalidCursorException` (→ 400 `INVALID_CURSOR`)
- [ ] A.4 Unit tests for `Cursor`: round-trip; malformed base64; malformed JSON; missing `seq` field; non-integer `seq`

## B. Persistence & messaging

- [ ] B.1 Extend `LedgerPersistencePort` with `listEntries(accountId, cursor, limit, types, from, to): List<LedgerEntry>` returning entries in `seq_no DESC` order
- [ ] B.2 Adapter SQL: `WHERE account_id = ? AND (cursor IS NULL OR seq_no < cursor) AND (types empty OR type IN (?,...)) AND (from IS NULL OR posted_at >= ?) AND (to IS NULL OR posted_at < ?) ORDER BY seq_no DESC LIMIT ?`
- [ ] B.3 Integration tests for `listEntries` adapter — pagination, type filter, date range filter

## C. Services

- [ ] C.1 Implement `ListLedgerEntriesService`: validate account exists (404 if not), parse cursor, clamp limit to 200, delegate to port, compute `nextCursor`
- [ ] C.2 Unit tests for service with mocked port

## D. Controllers & DTOs

- [ ] D.1 Finalize `ListLedgerEntriesController` with query parameters: `cursor` (optional), `limit` (default 50, clamped to 200), `type` (repeatable; one of `CREDIT|DEBIT|REVERSAL|INTEREST`), `from` (inclusive `Instant`), `to` (exclusive `Instant`)
- [ ] D.2 `nextCursor` encoded from the last (lowest seqNo) entry's `seqNo`; `null` when fewer than `limit` rows returned
- [ ] D.3 OpenAPI annotations + examples showing cursor pagination AND a clear note that filters must be repeated on subsequent pages
- [ ] D.4 Integration tests:
  - First page returns newest 50 + non-null `nextCursor` when more rows exist
  - Final page returns remaining rows + `nextCursor=null`
  - Cursor pagination stable under concurrent writes: insert N rows between page-1 and page-2 requests; page-2 from page-1's `nextCursor` excludes the new rows (since they have higher seqNo)
  - Concurrent writes don't cause skips or duplicates
  - `type=CREDIT&type=DEBIT` excludes REVERSAL and INTEREST entries
  - `limit=10000` clamped to 200
  - Invalid cursor → 400 `INVALID_CURSOR`
  - Filter NOT carried across cursor: page-2 with original filter dropped returns all types from that seqNo onward
  - Account not found → 404 `ACCOUNT_NOT_FOUND`
  - `from`/`to` filters apply at the SQL layer

## Build & verify

- [ ] V.1 `./gradlew :services:account-service:spotlessApply`
- [ ] V.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] V.3 `./gradlew :services:account-service:test`
- [ ] V.4 `scripts/lint.sh` clean
- [ ] V.5 `helm lint services/account-service/deploy/helm/account-service`

## OpenSpec finalization

- [ ] F.1 `openspec status --change "add-list-entries"` reports all artifacts done
- [ ] F.2 After implementation and merge, run `/opsx:archive add-list-entries`
