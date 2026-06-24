## Why

Every mutating endpoint in `account-service` needs duplicate-request safety. Network retries, client double-clicks, and race conditions all produce identical requests that must not double-effect (no double-credit, no double-freeze, no double-PATCH). A first-class idempotency layer — required header, canonical hashing, deterministic replay — is a prerequisite for every feature change that follows ([add-account-management](../add-account-management/), [add-ledger](../add-ledger/), [add-overdraft-interest](../add-overdraft-interest/)).

## What Changes

- `Idempotency-Key` header required on every mutating endpoint (introduced by subsequent changes).
- `idempotency_record` table scoped by `(principal, idempotency_key)` with 24h TTL.
- Replay semantics: same key + same canonical body → cached response; same key + different body → `422`; same key in-flight → `409`; missing header → `400`.
- SHA-256 of canonicalized JSON body as the equality test; canonicalization rules pinned in the spec (sorted keys recursive, no whitespace, BigDecimal scale preserved, explicit `null` distinguished from missing).
- Hourly `@Scheduled` cleanup batched 1000 rows/iter, with a backlog gauge so operators see when cadence falls behind.
- Ledger-level `UNIQUE (account_id, idempotency_key)` backstop lands in [add-ledger](../add-ledger/); this change provides the record-level guard upstream.

## Capabilities

### New Capabilities

- `idempotency`: header contract, record storage with `(principal, key)` scope and 24h TTL, replay rules, canonicalization algorithm pinned to eliminate ambiguity, hourly cleanup job, backlog gauge for under-paced cleanup detection.

## Impact

- **New cross-cutting infrastructure** under `services/account-service/idempotency/`.
- **New Flyway migration** `V00x__idempotency_record.sql` (numbering coordinated with other changes that land first).
- **No new `libs.versions.toml` entries** — Jackson is already on the classpath via Spring Boot.
- **New Micrometer metrics**: `idempotency.replay.count`, `idempotency.cleanup.purged.count`, `idempotency.expired.backlog.gauge`.
- Subsequent feature changes (`add-account-management`, `add-ledger`, `add-overdraft-interest`) wrap every mutating endpoint in the guard introduced here.
