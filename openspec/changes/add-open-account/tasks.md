> Heavy change: pulls in idempotency, outbox + Pub/Sub, pessimistic lock, X-Principal, and the open endpoint itself. Every later mutating endpoint reuses what lands here.

## 0. Skeleton

- [ ] 0.1 Add `libs.versions.toml` aliases: `spring-cloud-gcp-pubsub` (or chosen Pub/Sub starter), `spring-boot-starter-aop`
- [ ] 0.2 Wire into `services/account-service/build.gradle`
- [ ] 0.3 Define `IdempotencyPort` interface: `tryAcquireInFlight`, `complete`, `fetch`, `purgeExpired`, `countExpiredBacklog` — method signatures only
- [ ] 0.4 Define `OutboxPort` interface: insert, claim batch, mark published, mark DLQ-routed — method signatures only
- [ ] 0.5 Define `EventPublisherPort` interface — method signature only
- [ ] 0.6 Define `CustomerPort.validate(customerId): boolean` interface
- [ ] 0.7 Sealed `AccountEvent` interface (or enum) seeded with `account.opened` — stub event type
- [ ] 0.8 `openaccount/` feature package: stub `OpenAccountService`, stub `OpenAccountController` (`POST /api/v1/accounts`), `OpenAccountRequest` record, `OpenAccountResponse` record
- [ ] 0.9 Stub `IdempotencyGuard` service, `RequestCanonicalizer` bean, `IdempotencyKeyHeaderArgumentResolver` — constructors and method signatures only
- [ ] 0.10 Stub `OutboxPollerJob`, `OutboxRetentionJob`, `IdempotencyCleanupJob` — `@Scheduled` with empty bodies
- [ ] 0.11 `X-Principal` filter stub populating a request-scoped `PrincipalContext`
- [ ] 0.12 Add error types: `InvalidCurrencyException`, `InvalidOverdraftLimitException`, `OpeningDepositNotYetSupportedException`, `IdempotencyKeyConflictException`, `ResourceBusyException` (bodies deferred)
- [ ] 0.13 Wire all service beans and stubs in config; always-valid stub for `CustomerPort`

## A. Domain model

- [ ] A.1 Flesh out `AccountEvent.opened` event payload
- [ ] A.2 Flesh out exception mappings in `GlobalExceptionHandler`
- [ ] A.3 Implement `RequestCanonicalizer`: dedicated Jackson `ObjectMapper` per design D1
- [ ] A.4 Implement `IdempotencyGuard` decision logic: canonicalize → SHA-256 → query record → return `{NEW | REPLAY(cachedResponse) | CONFLICT_BODY | IN_FLIGHT}`
- [ ] A.5 Implement `IdempotencyKeyHeaderArgumentResolver` validation (≤255 chars, non-empty)
- [ ] A.6 Implement `X-Principal` filter populating `PrincipalContext`; reject missing header on mutating endpoints with 400 Bad Request
- [ ] A.7 Unit tests for `RequestCanonicalizer`: same content different key order → identical hash; numeric scale preserved; explicit null vs missing differ
- [ ] A.8 Unit tests for `IdempotencyGuard` decision table

## B. Persistence & messaging

- [ ] B.1 Flyway `V002__idempotency_record.sql` per spec: `idempotency_key`, `principal`, `method`, `path`, `request_hash`, `response_status`, `response_body`, `state`, `created_at`, `expires_at`; `UNIQUE(principal, idempotency_key)`; partial `INDEX(expires_at) WHERE state = 'COMPLETED'`
- [ ] B.2 `IdempotencyRecordJdbcAdapter` using `JdbcClient`; `INSERT … ON CONFLICT DO NOTHING` for `tryAcquireInFlight`
- [ ] B.3 Flyway `V003__outbox.sql` per spec
- [ ] B.4 `OutboxJdbcAdapter` using `JdbcClient`; batch claim with `SELECT … FOR UPDATE SKIP LOCKED ORDER BY occurred_at, aggregate_seq_no LIMIT 100`
- [ ] B.5 `PubSubEventPublisherAdapter` implementing `EventPublisherPort`; MUST set `aggregate_id` as Pub/Sub ordering key on every message
- [ ] B.6 Extend `AccountPersistencePort` with `findByIdForUpdate(id)` (acquires `PESSIMISTIC_WRITE` lock AND atomically returns the assigned `aggregate_seq_no` by reading + incrementing `next_event_seq` in the same query)
- [ ] B.7 Add `insert(account)` method on the port that locks the new row immediately after insert and returns the assigned `aggregate_seq_no = 1`
- [ ] B.8 Pub/Sub topic + DLQ names exposed as configurable properties (`account-service.events.topic`, `account-service.events.dlq-topic`)
- [ ] B.9 Extend local-dev `docker-compose.yml` with a Pub/Sub emulator
- [ ] B.10 Testcontainers Pub/Sub emulator wired in test profile via `@Bean`
- [ ] B.11 Integration tests for adapters (idempotency CRUD, outbox claim/publish, Pub/Sub ordering key)

## C. Services

- [ ] C.1 Implement `OpenAccountService`: idempotency guard → validate currency (ISO-4217), overdraft limit (≥0), customer (stub) → insert `account` row (status OPEN, balance_minor=0, next_event_seq=1) → enqueue `account.opened` outbox row with `aggregate_seq_no=1` → return `201 Created`
- [ ] C.2 `openingDeposit` if present → reject with `400 OPENING_DEPOSIT_NOT_YET_SUPPORTED` (lifted by [add-credit-account](../add-credit-account/))
- [ ] C.3 Records `actorId` from `PrincipalContext` on the outbox event
- [ ] C.4 AOP aspect (or explicit wrap helper) applies the idempotency guard at the controller boundary
- [ ] C.5 Implement `IdempotencyCleanupJob`: `@Scheduled` hourly, batched 1000 rows/iter; emits `idempotency.cleanup.purged.count`; samples `idempotency.expired.backlog.gauge`; WARN log if > threshold for two consecutive runs
- [ ] C.6 Implement `OutboxPollerJob`: `@Scheduled(fixedDelayString="${account-service.outbox.poll-interval:PT0.2S}")`; batches up to 100; on failure increments `attempt_count`+`last_error`; routes to DLQ after `max-attempts` (default 8) with `dlqReason`
- [ ] C.7 Implement `OutboxRetentionJob`: `@Scheduled` daily; deletes rows where `published_at < NOW() - 7d`, batched
- [ ] C.8 Map `PessimisticLockingFailureException` (lock timeout) to `503 RESOURCE_BUSY` with `Retry-After: 1` header in `GlobalExceptionHandler`
- [ ] C.9 Map idempotency errors via `GlobalExceptionHandler`: missing/empty → 400, body mismatch → 422, in-flight → 409, all `type=https://api.project-seed.dev/problems/idempotency-key-conflict`

## D. Controllers & DTOs

- [ ] D.1 Finalize `OpenAccountController` wiring, `OpenAccountRequest(customerId, currency, displayName?, overdraftLimitMinor?, openingDeposit?)`, `OpenAccountResponse` matching `AccountResponse` from [add-get-account](../add-get-account/)
- [ ] D.2 `idempotency.replay.count` counter with `endpoint` tag
- [ ] D.3 OpenAPI annotations + examples; surface 24h idempotency contract
- [ ] D.4 Integration tests:
  - Open happy path: returns `201`, account exists with `OPEN` status + `next_event_seq=2` (bumped to 2 after the open emit), outbox contains one `account.opened` with `aggregateSeqNo=1`
  - Idempotency: replay same body + same key → cached `201`, no duplicate row, no duplicate event
  - Idempotency: same key + different body → 422
  - Idempotency: concurrent same-key requests → one wins, the other 409
  - Idempotency cleanup batches and surfaces backlog gauge
  - Open with missing `X-Principal` → 400
  - Open with missing `Idempotency-Key` → 400
  - Open with invalid currency → 422 `INVALID_CURRENCY`
  - Open with negative overdraft → 422 `INVALID_OVERDRAFT_LIMIT`
  - Open with `openingDeposit` → 400 `OPENING_DEPOSIT_NOT_YET_SUPPORTED`
  - Outbox publisher: poller publishes with `aggregate_id` as ordering key (assert on emulator metadata)
  - Outbox: two parallel pollers via `SKIP LOCKED` don't double-publish
  - Outbox: failure increments `attempt_count`; max attempts → DLQ
  - Outbox: retention prunes 7d+ rows
  - Outbox: lag gauge reflects backlog

## E. Cross-cutting

- [ ] E.1 `outbox.lag.gauge` sampled at 10s; `outbox.publish.duration` histogram (tags `event_type`, `outcome`); `outbox.dlq.count` counter
- [ ] E.2 Document consumer contract in README: at-least-once, dedupe on `eventId`, enable ordering-key delivery, gap-buffer pattern
- [ ] E.3 Default alert threshold in runbook: `outbox.lag.gauge > 1000 for >5 min` pages on-call
- [ ] E.4 Helm chart additions: `values.yaml` adds `pubsub.projectId`, `pubsub.topic`, `pubsub.dlqTopic`, `pubsub.credentialsSecretName`
- [ ] E.5 Deployment template: env `SPRING_CLOUD_GCP_PROJECT_ID`, `ACCOUNT_SERVICE_EVENTS_TOPIC`, `ACCOUNT_SERVICE_EVENTS_DLQ_TOPIC` from values; mount `GOOGLE_APPLICATION_CREDENTIALS` from referenced Secret
- [ ] E.6 `helm template` with defaults still renders valid manifests; `helm lint` clean

## Build & verify

- [ ] V.1 `./gradlew :services:account-service:spotlessApply`
- [ ] V.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] V.3 `./gradlew :services:account-service:test`
- [ ] V.4 `./gradlew :services:account-service:buildHealth` clean
- [ ] V.5 `scripts/lint.sh` clean
- [ ] V.6 `./gradlew :services:account-service:jibDockerBuild` produces a local image
- [ ] V.7 `helm lint services/account-service/deploy/helm/account-service`
- [ ] V.8 Manual: install via Helm, POST + GET works end-to-end

## OpenSpec finalization

- [ ] F.1 `openspec status --change "add-open-account"` reports all artifacts done
- [ ] F.2 After implementation and merge, run `/opsx:archive add-open-account`
