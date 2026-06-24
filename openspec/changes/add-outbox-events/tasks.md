> This change introduces cross-cutting outbox infrastructure. No user-facing endpoints; subsequent feature changes emit events through the contract defined here.

## 1. Schema

- [ ] 1.1 Flyway migration `V00x__outbox.sql` (pick a non-colliding number): columns per `outbox-events` spec — `id UUID PK`, `event_type`, `schema_version SMALLINT`, `aggregate_id UUID NOT NULL`, `aggregate_seq_no BIGINT NOT NULL` (per-account event sequence), `payload JSONB`, `occurred_at TIMESTAMPTZ`, `published_at TIMESTAMPTZ NULL`, `attempt_count INT DEFAULT 0`, `last_error TEXT NULL`; `UNIQUE(aggregate_id, aggregate_seq_no)`; partial `INDEX(published_at, occurred_at) WHERE published_at IS NULL`

## 2. Libs + config

- [ ] 2.1 Add `libs.versions.toml` aliases: `spring-cloud-gcp-pubsub` (or chosen Pub/Sub starter), `spring-boot-starter-aop`
- [ ] 2.2 Wire into `services/account-service/build.gradle` via `libs.<alias>`
- [ ] 2.3 Pub/Sub topic + DLQ names exposed as configurable properties (`account-service.events.topic`, `account-service.events.dlq-topic`)

## 3. Ports + adapters

- [ ] 3.1 Define `OutboxPort` (insert event in same TX with caller-supplied `aggregate_seq_no`, claim batch with `FOR UPDATE SKIP LOCKED`, mark published, mark DLQ-routed) and `EventPublisherPort` (publish to main + DLQ topics)
- [ ] 3.2 `OutboxJdbcAdapter` using `JdbcClient`; batch claim with `SELECT … FOR UPDATE SKIP LOCKED ORDER BY occurred_at, aggregate_seq_no LIMIT 100`
- [ ] 3.3 `PubSubEventPublisherAdapter` implementing `EventPublisherPort`; MUST set the row's `aggregate_id` as the Pub/Sub ordering key on every published message
- [ ] 3.4 Sealed interface `AccountEvent` (or enum) listing the event-type catalog (12 types): `account.opened`, `account.frozen`, `account.unfrozen`, `account.closed`, `account.closed_with_residual`, `account.credited`, `account.debited`, `account.reversed`, `account.reversal_overdraft_breach`, `account.interest_charged`, `account.overdraft_limit_changed`, `account.display_name_changed`. Compile-time rejection of unknown types.

## 4. Jobs

- [ ] 4.1 `OutboxPollerJob` `@Scheduled(fixedDelayString="${account-service.outbox.poll-interval:PT0.2S}")`; batches up to `100`; on failure increments `attempt_count` + `last_error`; on `attempt_count >= max-attempts` routes to DLQ with `dlqReason`
- [ ] 4.2 `OutboxRetentionJob` `@Scheduled` daily; deletes rows where `published_at < NOW() - 7d`, batched

## 5. Metrics + docs

- [ ] 5.1 `outbox.lag.gauge` Micrometer gauge sampled at `10s`; `outbox.publish.duration` histogram (tags `event_type`, `outcome`); `outbox.dlq.count` counter (tag `event_type`)
- [ ] 5.2 Default alert threshold documented in runbook: `outbox.lag.gauge > 1000 for >5 min` pages on-call
- [ ] 5.3 Document the consumer contract in `services/account-service/README.md`: at-least-once delivery, dedupe on `eventId`, enable ordering-key delivery, gap-buffer pattern (wait briefly for missing `aggregateSeqNo`, then fall back to REST query for resync), cross-account ordering NOT guaranteed

## 6. Local dev + test infra

- [ ] 6.1 Extend local-dev `docker-compose.yml` under `services/account-service/local-dev/` with a Pub/Sub emulator
- [ ] 6.2 Testcontainers Pub/Sub emulator wired in test profile via `@Bean`

## 7. Integration tests

- [ ] 7.1 Poller publishes happy path with `aggregate_id` as ordering key (assert on the emulator's recorded message metadata)
- [ ] 7.2 `SKIP LOCKED` allows two parallel pollers without re-publishing
- [ ] 7.3 Publish failure increments `attempt_count` and records `last_error`
- [ ] 7.4 DLQ after max attempts with envelope plus `dlqReason` / `lastError` attributes
- [ ] 7.5 Retention prunes 7d+ rows
- [ ] 7.6 Lag gauge reflects backlog
- [ ] 7.7 Consumer-gap simulation: publish events 1,2,3 then drop 2; subscriber buffers and recovers when 2 arrives on retry

## 8. Build & verify

- [ ] 8.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 8.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 8.3 `./gradlew :services:account-service:test`
- [ ] 8.4 `./gradlew :services:account-service:buildHealth` clean
- [ ] 8.5 `scripts/lint.sh` clean
- [ ] 8.6 `helm lint services/account-service/deploy/helm/account-service` still passes (no chart changes in this capability beyond optional ConfigMap entries for topic names)

## 9. OpenSpec finalization

- [ ] 9.1 `openspec status --change "add-outbox-events"` reports all artifacts done
- [ ] 9.2 After implementation and merge, run `/opsx:archive add-outbox-events`
