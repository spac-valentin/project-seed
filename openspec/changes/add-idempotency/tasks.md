> This change introduces cross-cutting idempotency infrastructure. No user-facing endpoints; subsequent feature changes wrap their mutations in the guard defined here.

## 1. Schema

- [ ] 1.1 Flyway migration `V00x__idempotency_record.sql` (pick a non-colliding number relative to migrations from other changes that land first): columns per `idempotency` spec — `idempotency_key`, `principal`, `method`, `path`, `request_hash`, `response_status`, `response_body`, `state` (`IN_FLIGHT | COMPLETED`), `created_at`, `expires_at`; `UNIQUE(principal, idempotency_key)`; partial `INDEX(expires_at) WHERE state = 'COMPLETED'`

## 2. Ports + adapter

- [ ] 2.1 Define `IdempotencyPort` (`tryAcquireInFlight`, `complete`, `fetch`, `purgeExpired`, `countExpiredBacklog`)
- [ ] 2.2 `IdempotencyRecordJdbcAdapter` using `JdbcClient`; `INSERT … ON CONFLICT DO NOTHING` for `tryAcquireInFlight`

## 3. Header + canonicalization

- [ ] 3.1 `IdempotencyKeyHeaderArgumentResolver` (or filter) reading and validating the `Idempotency-Key` header (≤255 chars, non-empty)
- [ ] 3.2 `RequestCanonicalizer` bean: dedicated Jackson `ObjectMapper` configured with `MapperFeature.SORT_PROPERTIES_ALPHABETICALLY=true`, `JsonInclude.Include.ALWAYS`, `DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS=true`, `JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN=true`. Produces UTF-8 bytes for SHA-256 hashing per the spec
- [ ] 3.3 Unit tests for `RequestCanonicalizer`: same content different key order → identical hash; numeric scale preserved (`"100.00"` ≠ `"100.0"`); explicit `null` vs missing field → different hash; array order preserved (semantic)

## 4. Guard service

- [ ] 4.1 `IdempotencyGuard` service: canonicalize via `RequestCanonicalizer`, SHA-256 hash, query existing record, return typed result `{NEW | REPLAY(cachedResponse) | CONFLICT_BODY | IN_FLIGHT}`
- [ ] 4.2 AOP aspect or explicit-wrap helper to apply the guard at the controller boundary (pick one approach; document in README)
- [ ] 4.3 Map idempotency errors via `GlobalExceptionHandler`: missing/empty header → `400`, body mismatch → `422`, in-flight → `409`, all with `code=IDEMPOTENCY_KEY_CONFLICT`
- [ ] 4.4 Unit tests for `IdempotencyGuard` decision table covering `NEW / REPLAY / CONFLICT_BODY / IN_FLIGHT`

## 5. Cleanup job + metrics

- [ ] 5.1 `IdempotencyCleanupJob` `@Scheduled` hourly, batched delete (1000 rows/iter) of expired rows. Emits `idempotency.cleanup.purged.count` counter on each purged row. Samples `idempotency.expired.backlog.gauge` at the start of each run; logs at WARN if the gauge exceeds `account-service.idempotency.backlog-threshold` (default `100000`) for two consecutive runs
- [ ] 5.2 `idempotency.replay.count` counter with `endpoint` tag

## 6. Integration tests

- [ ] 6.1 Replay returns cached response with no duplicate side effects
- [ ] 6.2 Differing body returns `422 IDEMPOTENCY_KEY_CONFLICT`
- [ ] 6.3 In-flight returns `409 IDEMPOTENCY_KEY_CONFLICT`
- [ ] 6.4 Distinct principals share a key independently
- [ ] 6.5 Cleanup purges expired in batches of 1000
- [ ] 6.6 Backlog-threshold WARN fires when configured low

## 7. Build & verify

- [ ] 7.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 7.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 7.3 `./gradlew :services:account-service:test`
- [ ] 7.4 `scripts/lint.sh` clean
- [ ] 7.5 `helm lint services/account-service/deploy/helm/account-service` still passes (no chart changes needed for this capability)

## 8. OpenSpec finalization

- [ ] 8.1 `openspec status --change "add-idempotency"` reports all artifacts done
- [ ] 8.2 After implementation and merge, run `/opsx:archive add-idempotency`
