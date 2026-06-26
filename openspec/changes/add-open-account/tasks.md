> Heavy change: pulls in idempotency, outbox + Pub/Sub, pessimistic lock, X-Principal, and the open endpoint itself. Every later mutating endpoint reuses what lands here.

## 1. Libs + config

- [ ] 1.1 Add `libs.versions.toml` aliases: `spring-cloud-gcp-pubsub` (or chosen Pub/Sub starter), `spring-boot-starter-aop`
- [ ] 1.2 Wire into `services/account-service/build.gradle`
- [ ] 1.3 Pub/Sub topic + DLQ names exposed as configurable properties (`account-service.events.topic`, `account-service.events.dlq-topic`)

## 2. Idempotency infrastructure

- [ ] 2.1 Flyway `V002__idempotency_record.sql` per spec: `idempotency_key`, `principal`, `method`, `path`, `request_hash`, `response_status`, `response_body`, `state`, `created_at`, `expires_at`; `UNIQUE(principal, idempotency_key)`; partial `INDEX(expires_at) WHERE state = 'COMPLETED'`
- [ ] 2.2 `IdempotencyPort` (`tryAcquireInFlight`, `complete`, `fetch`, `purgeExpired`, `countExpiredBacklog`)
- [ ] 2.3 `IdempotencyRecordJdbcAdapter` using `JdbcClient`; `INSERT … ON CONFLICT DO NOTHING` for `tryAcquireInFlight`
- [ ] 2.4 `IdempotencyKeyHeaderArgumentResolver` validating the header (≤255 chars, non-empty)
- [ ] 2.5 `RequestCanonicalizer` bean: dedicated Jackson `ObjectMapper` per design D1
- [ ] 2.6 `IdempotencyGuard` service: canonicalize → SHA-256 → query record → return `{NEW | REPLAY(cachedResponse) | CONFLICT_BODY | IN_FLIGHT}`
- [ ] 2.7 AOP aspect (or explicit wrap helper) applies the guard at the controller boundary
- [ ] 2.8 Map idempotency errors via `GlobalExceptionHandler`: missing/empty → 400, body mismatch → 422, in-flight → 409, all `type=https://api.project-seed.dev/problems/idempotency-key-conflict`
- [ ] 2.9 `IdempotencyCleanupJob` `@Scheduled` hourly, batched 1000 rows/iter; emits `idempotency.cleanup.purged.count`; samples `idempotency.expired.backlog.gauge`; WARN log if > threshold for two consecutive runs
- [ ] 2.10 `idempotency.replay.count` counter with `endpoint` tag
- [ ] 2.11 Unit tests for `RequestCanonicalizer`: same content different key order → identical hash; numeric scale preserved; explicit null vs missing differ
- [ ] 2.12 Unit tests for `IdempotencyGuard` decision table

## 3. Outbox infrastructure

- [ ] 3.1 Flyway `V003__outbox.sql` per spec
- [ ] 3.2 `OutboxPort` (insert in same TX with caller-supplied `aggregate_seq_no`, claim batch, mark published, mark DLQ-routed)
- [ ] 3.3 `OutboxJdbcAdapter` using `JdbcClient`; batch claim with `SELECT … FOR UPDATE SKIP LOCKED ORDER BY occurred_at, aggregate_seq_no LIMIT 100`
- [ ] 3.4 `EventPublisherPort` + `PubSubEventPublisherAdapter`; MUST set `aggregate_id` as Pub/Sub ordering key on every message
- [ ] 3.5 Sealed `AccountEvent` interface (or enum) seeded with `account.opened`; compile-time rejection of unknown types
- [ ] 3.6 `OutboxPollerJob` `@Scheduled(fixedDelayString="${account-service.outbox.poll-interval:PT0.2S}")`; batches up to 100; on failure increments `attempt_count`+`last_error`; routes to DLQ after `max-attempts` (default 8) with `dlqReason`
- [ ] 3.7 `OutboxRetentionJob` `@Scheduled` daily; deletes rows where `published_at < NOW() - 7d`, batched
- [ ] 3.8 `outbox.lag.gauge` sampled at 10s; `outbox.publish.duration` histogram (tags `event_type`, `outcome`); `outbox.dlq.count` counter
- [ ] 3.9 Document consumer contract in README: at-least-once, dedupe on `eventId`, enable ordering-key delivery, gap-buffer pattern
- [ ] 3.10 Default alert threshold in runbook: `outbox.lag.gauge > 1000 for >5 min` pages on-call

## 4. Lock + actor

- [ ] 4.1 `X-Principal` filter populating a request-scoped `PrincipalContext`; rejects missing header on mutating endpoints with 400 Bad Request
- [ ] 4.2 Extend `AccountPersistencePort` with `findByIdForUpdate(id)` (acquires `PESSIMISTIC_WRITE` lock AND atomically returns the assigned `aggregate_seq_no` by reading + incrementing `next_event_seq` in the same query) — for use by future endpoints
- [ ] 4.3 Add `insert(account)` method on the port that locks the new row immediately after insert and returns the assigned `aggregate_seq_no = 1`
- [ ] 4.4 Map `PessimisticLockingFailureException` (lock timeout) to `503 RESOURCE_BUSY` with `Retry-After: 1` header in `GlobalExceptionHandler`

## 5. Open endpoint

- [ ] 5.1 Define `CustomerPort.validate(customerId): boolean`; always-valid stub bean in `config/`
- [ ] 5.2 `openaccount/` feature package: `OpenAccountService`, `OpenAccountController` (`POST /api/v1/accounts`)
- [ ] 5.3 `OpenAccountRequest(customerId, currency, displayName?, overdraftLimitMinor?, openingDeposit?)`; `OpenAccountResponse` matching `AccountResponse` from [add-get-account](../add-get-account/)
- [ ] 5.4 Service flow: idempotency guard → validate currency (ISO-4217), overdraft limit (≥0), customer (stub) → insert `account` row (status OPEN, balance_minor=0, next_event_seq=1) → enqueue `account.opened` outbox row with `aggregate_seq_no=1` → return `201 Created`
- [ ] 5.5 `openingDeposit` if present → reject with `400 OPENING_DEPOSIT_NOT_YET_SUPPORTED` (lifted by [add-credit-account](../add-credit-account/))
- [ ] 5.6 Records `actorId` from `PrincipalContext` on the outbox event
- [ ] 5.7 Add error types: `InvalidCurrencyException`, `InvalidOverdraftLimitException`, `OpeningDepositNotYetSupportedException`, `IdempotencyKeyConflictException`, `ResourceBusyException` (extends shared kernel)

## 6. Local dev + test infra

- [ ] 6.1 Extend local-dev `docker-compose.yml` with a Pub/Sub emulator
- [ ] 6.2 Testcontainers Pub/Sub emulator wired in test profile via `@Bean`

## 7. Helm chart additions

- [ ] 7.1 `values.yaml` adds `pubsub.projectId`, `pubsub.topic`, `pubsub.dlqTopic`, `pubsub.credentialsSecretName`
- [ ] 7.2 Deployment template: env `SPRING_CLOUD_GCP_PROJECT_ID`, `ACCOUNT_SERVICE_EVENTS_TOPIC`, `ACCOUNT_SERVICE_EVENTS_DLQ_TOPIC` from values; mount `GOOGLE_APPLICATION_CREDENTIALS` from referenced Secret
- [ ] 7.3 `helm template` with defaults still renders valid manifests; `helm lint` clean

## 8. Integration tests

- [ ] 8.1 Open happy path: returns `201`, account exists with `OPEN` status + `next_event_seq=2` (bumped to 2 after the open emit), outbox contains one `account.opened` with `aggregateSeqNo=1`
- [ ] 8.2 Idempotency: replay same body + same key → cached `201`, no duplicate row, no duplicate event
- [ ] 8.3 Idempotency: same key + different body → 422
- [ ] 8.4 Idempotency: concurrent same-key requests → one wins, the other 409
- [ ] 8.5 Idempotency cleanup batches and surfaces backlog gauge
- [ ] 8.6 Open with missing `X-Principal` → 400
- [ ] 8.7 Open with missing `Idempotency-Key` → 400
- [ ] 8.8 Open with invalid currency → 422 `INVALID_CURRENCY`
- [ ] 8.9 Open with negative overdraft → 422 `INVALID_OVERDRAFT_LIMIT`
- [ ] 8.10 Open with `openingDeposit` → 400 `OPENING_DEPOSIT_NOT_YET_SUPPORTED`
- [ ] 8.11 Outbox publisher: poller publishes with `aggregate_id` as ordering key (assert on emulator metadata)
- [ ] 8.12 Outbox: two parallel pollers via `SKIP LOCKED` don't double-publish
- [ ] 8.13 Outbox: failure increments `attempt_count`; max attempts → DLQ
- [ ] 8.14 Outbox: retention prunes 7d+ rows
- [ ] 8.15 Outbox: lag gauge reflects backlog

## 9. Build & verify

- [ ] 9.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 9.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 9.3 `./gradlew :services:account-service:test`
- [ ] 9.4 `./gradlew :services:account-service:buildHealth` clean
- [ ] 9.5 `scripts/lint.sh` clean
- [ ] 9.6 `./gradlew :services:account-service:jibDockerBuild` produces a local image
- [ ] 9.7 `helm lint services/account-service/deploy/helm/account-service`
- [ ] 9.8 Manual: install via Helm, POST + GET works end-to-end

## 10. OpenSpec finalization

- [ ] 10.1 `openspec status --change "add-open-account"` reports all artifacts done
- [ ] 10.2 After implementation and merge, run `/opsx:archive add-open-account`
