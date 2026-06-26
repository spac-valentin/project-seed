## ADDED Requirements

### Requirement: `Idempotency-Key` required on mutations

The system MUST require an `Idempotency-Key` header on every mutating endpoint: `POST /accounts`, `POST /accounts/{id}/credit`, `POST /accounts/{id}/debit`, `POST /accounts/{id}/reversal`, `POST /accounts/{id}/freeze`, `POST /accounts/{id}/unfreeze`, `POST /accounts/{id}/close`, and `PATCH /accounts/{id}`. The value MUST be a non-empty string of at most `255` characters. Missing or empty values MUST cause a `400 Bad Request` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict` (variant: missing).

#### Scenario: Missing header

- **WHEN** a client posts a credit without the `Idempotency-Key` header
- **THEN** the system returns `400 Bad Request` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict` and does not write any rows

#### Scenario: Empty header value

- **WHEN** a client posts with `Idempotency-Key: ` (empty)
- **THEN** the system returns `400 Bad Request` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict`

### Requirement: Idempotency record storage

The system MUST persist idempotency records in an `idempotency_record` table with at least the following columns: `idempotency_key` (string), `principal` (string), `method` (string), `path` (string), `request_hash` (SHA-256 of the canonicalized request body), `response_status` (smallint), `response_body` (text or jsonb), `state` (enum `IN_FLIGHT | COMPLETED`), `created_at` (`Instant`), `expires_at` (`Instant`). A UNIQUE constraint MUST exist on `(principal, idempotency_key)`. Records MUST be written in the same database transaction as the underlying state change.

#### Scenario: Record created in same transaction

- **WHEN** a successful credit commits
- **THEN** the `idempotency_record` row for that request is present in the same transaction and has `state=COMPLETED`

#### Scenario: In-flight record left behind on crash

- **WHEN** the process crashes after inserting the `IN_FLIGHT` record but before completing
- **THEN** the next replay with the same key SHALL find the `IN_FLIGHT` record (subject to the in-flight rules) and the eventual cleanup job will purge it after expiry

### Requirement: Request canonicalization for hashing

The system MUST compute `request_hash` as `SHA-256(canonical_bytes)` where `canonical_bytes` is the request body serialized as UTF-8 JSON with these canonicalization rules:

- Object keys sorted lexicographically (ASCII code-point order), recursively at every nesting depth.
- No whitespace between tokens.
- Numbers preserved as written: when the framework parses the body into a tree, numeric values MUST round-trip via `BigDecimal` and re-emit with their original scale (so `"100.00"` and `"100.0"` produce different bytes).
- Strings serialized with the minimal-escape form (only the characters required by RFC 8259 are escaped).
- Arrays preserved in declared order (order is semantic).
- `null` and missing fields are distinguished: `{"x": null}` and `{}` canonicalize to different bytes and therefore different hashes.

The reference implementation MUST use Jackson with `MapperFeature.SORT_PROPERTIES_ALPHABETICALLY`, `JsonInclude.Include.ALWAYS`, `DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS=true`, and `JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN=true`. The canonicalization is intentionally independent of the JSON the client sent on the wire — clients can use any key order or whitespace and the server will match them.

#### Scenario: Same content, different key order

- **WHEN** two requests post `{"amount":{"amount":"100.00","currency":"EUR"}}` and `{"amount":{"currency":"EUR","amount":"100.00"}}` with the same `Idempotency-Key`
- **THEN** both canonicalize to the same bytes; the second is treated as a replay and returns the cached response

#### Scenario: Numeric scale matters

- **WHEN** the first request posts `{"amount":{"amount":"100.00","currency":"EUR"}}` and a later request posts `{"amount":{"amount":"100.0","currency":"EUR"}}` with the same `Idempotency-Key`
- **THEN** the canonical bytes differ (different scale); the second is treated as a body conflict and returns `422` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict`

#### Scenario: Explicit null vs missing distinguished

- **WHEN** the first request posts `{"displayName":null}` and a later request posts `{}` with the same `Idempotency-Key`
- **THEN** the canonical bytes differ; the second is treated as a body conflict

### Requirement: Replay on matching key returns cached response

The system MUST detect duplicate requests by `(principal, idempotency_key)`. When the existing record's `state=COMPLETED` and the new request's `request_hash` equals the stored `request_hash`, the system MUST return the cached `response_status` and `response_body` and MUST NOT perform any further state change. The replay response MUST be byte-equivalent to the original except for headers required to be regenerated (e.g., `Date`).

#### Scenario: Duplicate credit returns cached response

- **WHEN** the client posts the identical credit body with the same `Idempotency-Key` twice
- **THEN** the second response has the same status and body as the first; the ledger contains exactly one new entry; the outbox contains exactly one new event

#### Scenario: Replay metric incremented

- **WHEN** a duplicate request returns a cached response
- **THEN** the `idempotency.replay.count` metric is incremented with a `endpoint` tag

### Requirement: Conflict on differing body

When the existing record's `state=COMPLETED` and the new request's `request_hash` differs from the stored hash for the same `(principal, idempotency_key)`, the system MUST return `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict` and MUST NOT perform any state change.

#### Scenario: Same key, different body

- **WHEN** the client reuses an idempotency key with a different `amount`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict` and writes no rows

### Requirement: In-flight conflict

When the existing record's `state=IN_FLIGHT` and the new request arrives with the same `(principal, idempotency_key)` (regardless of body), the system MUST return `409 Conflict` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict` (variant: in-flight).

#### Scenario: Concurrent duplicate

- **WHEN** two requests with the same `(principal, key)` arrive concurrently
- **THEN** exactly one acquires the `IN_FLIGHT` row (via `INSERT … ON CONFLICT DO NOTHING` or equivalent) and proceeds; the other receives `409 Conflict` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict`

### Requirement: Scope is `(principal, idempotency_key)`

The system MUST scope idempotency uniqueness to the tuple `(principal, idempotency_key)`. Identical keys submitted by different principals MUST be treated as distinct requests.

#### Scenario: Distinct principals share a key

- **WHEN** principal `A` and principal `B` each submit a credit with `Idempotency-Key: 42`
- **THEN** both requests succeed independently and each results in its own ledger entry

### Requirement: TTL is 24 hours

The system MUST set `expires_at = created_at + 24h` on every new idempotency record. Records past `expires_at` MUST be purged by an hourly `@Scheduled` cleanup job. A request whose key matches only an expired (purged) record MUST be processed as a new request.

Callers MUST NOT retry the same `Idempotency-Key` more than 24 hours after the original request — retries beyond the TTL window will be processed as new operations (e.g., a debit retried after 25 hours will debit a second time, with a fresh ledger row). The service's OpenAPI description on each mutating endpoint MUST surface this contract explicitly so client implementations cannot miss it.

#### Scenario: Replay after TTL

- **WHEN** a key replay arrives 25 hours after the original successful request
- **THEN** no idempotency record exists; the request proceeds as a brand-new operation (and may, for example, debit again)

### Requirement: Ledger-level uniqueness backstop for money operations

The system MUST enforce a partial UNIQUE constraint `(account_id, idempotency_key) WHERE idempotency_key IS NOT NULL` on `ledger_entry`. Two ledger inserts for the same `(account_id, idempotency_key)` MUST fail at the database, providing a last-resort guarantee against duplicate ledger rows even if the idempotency-record check is bypassed by a future bug.

#### Scenario: Duplicate ledger insert attempt

- **WHEN** a faulty path attempts to insert two ledger rows with the same `(accountId, idempotencyKey)`
- **THEN** the second insert raises a unique-constraint violation; the application MUST map this to `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict`

### Requirement: Cleanup of expired records

The system MUST run an `@Scheduled` cleanup hourly that deletes idempotency records where `expires_at < NOW()`. The job MUST batch deletes (1000 rows per iteration) to avoid long locks and MUST emit a `idempotency.cleanup.purged.count` counter of rows purged. The job MUST also expose an `idempotency.expired.backlog.gauge` gauge sampled at the start of each run, reflecting the count of records with `expires_at < NOW()` *before* the run begins. If the backlog gauge exceeds `100000` (operationally tunable) for more than two consecutive runs, the job SHOULD log at `WARN` and the deployment runbook SHOULD page on-call — sustained backlog indicates the hourly cadence cannot keep up with insert rate and the cadence or batch size MUST be tuned.

#### Scenario: Cleanup purges expired

- **WHEN** the cleanup runs and `N` records have `expires_at < NOW()`
- **THEN** all `N` records are deleted (in batches of 1000) and the purge counter increases by `N`

#### Scenario: Backlog gauge surfaces unkept-pace

- **WHEN** the backlog gauge exceeds the configured threshold at the start of a run
- **THEN** the run logs at `WARN` with the observed backlog so operators can detect that the cleanup cadence is insufficient
