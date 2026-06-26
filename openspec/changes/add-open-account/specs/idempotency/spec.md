## ADDED Requirements

### Requirement: `Idempotency-Key` required on mutations

The system MUST require an `Idempotency-Key` header on every mutating endpoint introduced by this change and every subsequent change (open, freeze, unfreeze, close, PATCH, credit, debit, reversal). The value MUST be a non-empty string of at most `255` characters. Missing or empty values MUST cause a `400 Bad Request` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict` (variant: missing).

#### Scenario: Missing header

- **WHEN** a client posts a mutating request without the `Idempotency-Key` header
- **THEN** the system returns `400 Bad Request` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict` and does not write any rows

#### Scenario: Empty header value

- **WHEN** a client posts with `Idempotency-Key: ` (empty)
- **THEN** the system returns `400 Bad Request` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict`

### Requirement: Idempotency record storage

The system MUST persist idempotency records in an `idempotency_record` table with at least: `idempotency_key`, `principal`, `method`, `path`, `request_hash` (SHA-256 of canonicalized body), `response_status`, `response_body`, `state` (enum `IN_FLIGHT | COMPLETED`), `created_at`, `expires_at`. A `UNIQUE(principal, idempotency_key)` constraint MUST exist. Records MUST be written in the same database transaction as the underlying state change.

#### Scenario: Record created in same transaction

- **WHEN** a successful open commits
- **THEN** the `idempotency_record` row for that request is present in the same transaction with `state=COMPLETED`

### Requirement: Request canonicalization for hashing

The system MUST compute `request_hash` as `SHA-256(canonical_bytes)` where `canonical_bytes` is the request body serialized as UTF-8 JSON with the following rules:

- Object keys sorted lexicographically (ASCII code-point order), recursively at every depth.
- No whitespace between tokens.
- Numbers preserved with original scale: parsed into `BigDecimal` and re-emitted with the original scale (so `"100.00"` and `"100.0"` produce different bytes).
- Strings with minimal-escape form (RFC 8259 minimum).
- Arrays preserved in declared order (order is semantic).
- Explicit `null` distinguished from missing field.

Reference implementation: Jackson with `MapperFeature.SORT_PROPERTIES_ALPHABETICALLY=true`, `JsonInclude.Include.ALWAYS`, `DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS=true`, `JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN=true`.

#### Scenario: Same content, different key order

- **WHEN** two requests post `{"customerId":"c","currency":"EUR"}` and `{"currency":"EUR","customerId":"c"}` with the same `Idempotency-Key`
- **THEN** both canonicalize to identical bytes; the second is treated as a replay and returns the cached response

#### Scenario: Numeric scale matters

- **WHEN** the first request posts `{"overdraftLimitMinor": 10000}` and a later request posts `{"overdraftLimitMinor": 10000.0}` with the same `Idempotency-Key`
- **THEN** the canonical bytes differ; the second is treated as a body conflict and returns `422 IDEMPOTENCY_KEY_CONFLICT`

### Requirement: Replay on matching key returns cached response

The system MUST detect duplicate requests by `(principal, idempotency_key)`. When the existing record's `state=COMPLETED` and the new request's `request_hash` equals the stored `request_hash`, the system MUST return the cached `response_status` and `response_body` and MUST NOT perform any further state change.

#### Scenario: Duplicate open returns cached response

- **WHEN** the client posts an identical open body with the same `Idempotency-Key` twice
- **THEN** the second response has the same status and body as the first; the database contains exactly one account; the outbox contains exactly one event

#### Scenario: Replay metric incremented

- **WHEN** a duplicate request returns a cached response
- **THEN** the `idempotency.replay.count` metric is incremented with an `endpoint` tag

### Requirement: Conflict on differing body

When the existing record's `state=COMPLETED` and the new request's `request_hash` differs from the stored hash, the system MUST return `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict`.

#### Scenario: Same key, different body

- **WHEN** the client reuses an idempotency key with a different `customerId`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict` and writes no rows

### Requirement: In-flight conflict

When the existing record's `state=IN_FLIGHT` and the new request arrives with the same `(principal, idempotency_key)`, the system MUST return `409 Conflict` with `type=https://api.project-seed.dev/problems/idempotency-key-conflict`.

#### Scenario: Concurrent duplicate

- **WHEN** two requests with the same `(principal, key)` arrive concurrently
- **THEN** exactly one acquires the `IN_FLIGHT` row via `INSERT … ON CONFLICT DO NOTHING` and proceeds; the other receives `409 Conflict`

### Requirement: Scope is `(principal, idempotency_key)`

The system MUST scope idempotency uniqueness to the tuple `(principal, idempotency_key)`. Identical keys submitted by different principals MUST be treated as distinct requests.

#### Scenario: Distinct principals share a key

- **WHEN** principal `A` and principal `B` each submit an open with `Idempotency-Key: 42`
- **THEN** both requests succeed independently

### Requirement: TTL is 24 hours

The system MUST set `expires_at = created_at + 24h`. Records past `expires_at` MUST be purged by an hourly `@Scheduled` cleanup job. A request whose key matches only an expired record MUST be processed as a new request. Callers MUST NOT retry the same `Idempotency-Key` beyond 24 hours; this contract MUST be surfaced in the OpenAPI description on every mutating endpoint.

#### Scenario: Replay after TTL

- **WHEN** a key replay arrives 25 hours after the original successful request
- **THEN** no idempotency record exists; the request proceeds as a brand-new operation

### Requirement: Cleanup of expired records

The system MUST run an `@Scheduled` cleanup hourly that deletes idempotency records where `expires_at < NOW()`. The job MUST batch deletes (1000 rows per iteration), MUST emit `idempotency.cleanup.purged.count` counter per purged row, and MUST sample `idempotency.expired.backlog.gauge` at the start of each run. If the backlog gauge exceeds `account-service.idempotency.backlog-threshold` (default `100000`) for two consecutive runs, the job SHOULD log at `WARN`.

#### Scenario: Cleanup purges expired

- **WHEN** the cleanup runs and `N` records have `expires_at < NOW()`
- **THEN** all `N` records are deleted in batches of 1000 and the purge counter increases by `N`
