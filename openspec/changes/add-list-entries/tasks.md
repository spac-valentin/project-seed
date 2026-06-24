## 1. ADR

- [ ] 1.1 Author `docs/adr/0003-cursor-pagination-for-ledger-endpoints.md` via `adr-new` documenting design D6
- [ ] 1.2 Update `docs/conventions/CONVENTIONS.md` ADR table to include ADR-0003

## 2. Cursor codec

- [ ] 2.1 Add `Cursor` codec: `Cursor.encode(long seqNo): String` and `Cursor.decode(String): Optional<Long>`
- [ ] 2.2 Base64-encoded JSON `{"seq":<long>}`; malformed input → `InvalidCursorException` (→ 400 `INVALID_CURSOR`)
- [ ] 2.3 Unit tests: round-trip; malformed base64; malformed JSON; missing `seq` field; non-integer `seq`

## 3. Persistence

- [ ] 3.1 Extend `LedgerPersistencePort` with `listEntries(accountId, cursor, limit, types, from, to): List<LedgerEntry>` returning entries in `seq_no DESC` order
- [ ] 3.2 Adapter SQL: `WHERE account_id = ? AND (cursor IS NULL OR seq_no < cursor) AND (types empty OR type IN (?,...)) AND (from IS NULL OR posted_at >= ?) AND (to IS NULL OR posted_at < ?) ORDER BY seq_no DESC LIMIT ?`

## 4. List entries endpoint

- [ ] 4.1 `listentries/` feature package: `ListLedgerEntriesService`, `ListLedgerEntriesController` (`GET /api/v1/accounts/{id}/entries`)
- [ ] 4.2 Query parameters: `cursor` (optional), `limit` (default 50, clamped to 200), `type` (repeatable; one of `CREDIT|DEBIT|REVERSAL|INTEREST`), `from` (inclusive `Instant`), `to` (exclusive `Instant`)
- [ ] 4.3 Response DTO `LedgerEntriesResponse(List<LedgerEntryResponse> entries, String nextCursor)`. `nextCursor` is encoded from the last (lowest seqNo) entry's `seqNo`; `null` when fewer than `limit` rows returned.
- [ ] 4.4 Return 404 `ACCOUNT_NOT_FOUND` if the account doesn't exist (consistent with other per-account endpoints)
- [ ] 4.5 OpenAPI annotations + examples showing cursor pagination AND a clear note that filters must be repeated on subsequent pages

## 5. Tests

- [ ] 5.1 Unit tests for service with mocked port
- [ ] 5.2 Integration tests:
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

## 6. Build & verify

- [ ] 6.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 6.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 6.3 `./gradlew :services:account-service:test`
- [ ] 6.4 `scripts/lint.sh` clean
- [ ] 6.5 `helm lint services/account-service/deploy/helm/account-service`

## 7. OpenSpec finalization

- [ ] 7.1 `openspec status --change "add-list-entries"` reports all artifacts done
- [ ] 7.2 After implementation and merge, run `/opsx:archive add-list-entries`
