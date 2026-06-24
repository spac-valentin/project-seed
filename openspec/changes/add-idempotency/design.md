## Context

The idempotency capability is cross-cutting infrastructure: every feature slice in `account-service` depends on it to make mutations safe under retry. The contract has to be airtight before any feature change can be implemented — ambiguity in canonicalization or replay rules would create silent double-effect bugs.

This change introduces only the idempotency-record machinery and its contract. The ledger-level `UNIQUE (account_id, idempotency_key)` backstop arrives with [add-ledger](../add-ledger/) and provides defense-in-depth at the DB layer.

## Goals / Non-Goals

**Goals**

- A canonical algorithm for request equality that two correctly-implemented clients cannot disagree on.
- Cache-and-replay for completed requests; conflict for differing bodies; in-flight detection for races.
- Independent of any specific feature; usable by every mutating endpoint that follows.

**Non-Goals**

- Idempotency on read endpoints (reads have no state to replay).
- Idempotency across services (each service scopes by its own `(principal, key)`).
- Client-side retry policy (caller's responsibility; the 24-hour window is the documented contract).

## Decisions

### D1. Required on every mutation; scope `(principal, idempotency_key)`

- Header `Idempotency-Key: <opaque string, ≤255 chars>`. Recommended UUID.
- Scope `(principal, idempotency_key)` in the `idempotency_record` table.
- TTL 24 hours from first request. Callers MUST NOT retry beyond TTL — beyond it the request is processed as a brand-new operation, surfaced in OpenAPI on every mutating endpoint.

**Alternatives considered.** (a) Idempotency on credit/debit only — rejected: race windows on open/close/freeze/PATCH lead to double-creates and inconsistent audit trails. (b) `(account_id, key)` scope — rejected: open does not yet have an account; `(principal, key)` is the only consistent scope across the entire mutating surface.

### D2. Canonicalization algorithm

`SHA-256(canonical_bytes)` where `canonical_bytes` is the JSON body serialized with:

- Object keys sorted lexicographically (ASCII code-point order), recursive at every depth.
- No whitespace between tokens.
- Numbers preserved as written: parsed into `BigDecimal` and re-emitted with the original scale (so `"100.00"` and `"100.0"` produce different bytes).
- Strings with minimal-escape form (RFC 8259 minimum).
- Arrays preserved in declared order (order is semantic).
- Explicit `null` distinguished from missing field.

Reference implementation: Jackson with `MapperFeature.SORT_PROPERTIES_ALPHABETICALLY=true`, `JsonInclude.Include.ALWAYS`, `DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS=true`, `JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN=true`.

**Why this matters.** Without a pinned algorithm, two correctly-implemented JSON parsers could disagree on `{"a":1,"b":2}` vs `{"b":2,"a":1}` — silently making a "replay" look like a "new request" or vice versa.

**Alternatives considered.** (a) RFC 8785 (JCS) — equivalent semantically, more rigorous spec, but Java library support is less mature in 2026; the chosen Jackson configuration produces canonicalization-equivalent output for typical bodies. (b) Hash the raw bytes — rejected: trivially defeated by whitespace or key-order differences in client-side serialization.

### D3. Replay semantics

- Same key + `COMPLETED` + matching hash → cached response (byte-equivalent except headers that must be regenerated, like `Date`).
- Same key + `COMPLETED` + differing hash → `422 IDEMPOTENCY_KEY_CONFLICT`.
- Same key + `IN_FLIGHT` → `409 IDEMPOTENCY_KEY_CONFLICT`.
- Missing or empty header → `400 IDEMPOTENCY_KEY_CONFLICT`.

### D4. Cleanup cadence and backlog detection

Hourly `@Scheduled` job, batched 1000 rows/iter to avoid long locks. Pre-run sample of `idempotency.expired.backlog.gauge` so operators see when the cleanup cadence cannot keep up with the insert rate; default WARN threshold `100000` for two consecutive runs. Threshold is operationally tunable.

## Risks / Trade-offs

- **24h TTL is a footgun**: callers retrying after 24h re-execute the operation. *Mitigation*: contract surfaced in OpenAPI on every mutating endpoint and in the runbook.
- **Canonicalization is implementation-bound to Jackson today**; switching JSON libraries later requires re-deriving the algorithm. *Mitigation*: the algorithm is specified in the spec (not in Jackson terms), so any compliant canonicalizer (e.g., RFC 8785) is a drop-in replacement.
- **Cleanup cadence may not keep up** under a flood of mutations. *Mitigation*: backlog gauge + WARN threshold surfaces the gap; operator tunes cadence or batch size.

## Migration Plan

Greenfield. No backfill.
