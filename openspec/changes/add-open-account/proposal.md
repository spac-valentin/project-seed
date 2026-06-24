## Why

After [add-list-accounts](../add-list-accounts/) and [add-get-account](../add-get-account/), the service can read accounts but cannot create them. This change adds `POST /api/v1/accounts` — the first mutating endpoint — and lights up all the cross-cutting infrastructure that subsequent mutating endpoints will reuse: idempotency, transactional outbox, Pub/Sub publisher, pessimistic locking, and the `X-Principal` actor model. After this change, customers can open accounts and downstream consumers can subscribe to `account.opened`.

This is the heaviest single change in the plan. Everything that arrives here makes every later mutation cheaper.

## What Changes

### Endpoint

- `POST /api/v1/accounts` body `{customerId, currency, displayName?, overdraftLimitMinor?, openingDeposit?}`. Returns `201 Created` with the account resource.
- Requires `Idempotency-Key` and `X-Principal` headers.
- `openingDeposit` is accepted in the request shape but **rejected with a clear error** until [add-credit-account](../add-credit-account/) lights up ledger machinery — the wire contract is stable from day one so clients don't break later.

### Idempotency infrastructure (new capability)

- `Idempotency-Key` header contract: ≤255 chars, non-empty, scope `(principal, idempotency_key)`, 24h TTL.
- `idempotency_record` table with `(principal, idempotency_key)` UNIQUE.
- Replay rules: same key + same canonical body → cached response; same + different body → 422; in-flight → 409; missing → 400.
- Pinned canonicalization algorithm: SHA-256 of canonicalized JSON (sorted keys recursive, no whitespace, BigDecimal scale preserved, explicit `null` distinguished from missing).
- Hourly cleanup job with backlog gauge.

### Outbox + Pub/Sub infrastructure (new capability)

- `outbox` table written in the same DB TX as the account insert.
- Per-account event sequence `aggregate_seq_no` assigned inside the locked critical section by reading + bumping `account.next_event_seq`.
- `@Scheduled` publisher batching up to 100 rows via `SELECT … FOR UPDATE SKIP LOCKED ORDER BY occurred_at, aggregate_seq_no`, publishing with `aggregate_id` as the Pub/Sub ordering key.
- DLQ after `max-attempts` (default 8); 7-day retention.
- Event envelope `{eventId, eventType, schemaVersion, aggregateId, aggregateSeqNo, occurredAt, data}`.
- Event-type catalog seeded with `account.opened` (the only event this change emits). Subsequent changes extend the catalog.
- Consumer guidance documented (at-least-once, dedupe on `eventId`, enable ordering keys, gap-buffer pattern).

### Account-management additions

- Open requirement with currency validation, overdraft-limit validation, opening-deposit stub.
- Concurrency lock requirement: every mutating operation (this one and all that follow) opens its DB TX with `SELECT … FOR UPDATE` on the account row, bumps `next_event_seq`, and commits. `lock_timeout = 5s`; on timeout `503 RESOURCE_BUSY` with `Retry-After: 1`.
- Lifecycle transitions requirement seeded: an account starts in `OPEN`. Subsequent changes add transition rules.

### Service infrastructure

- New `X-Principal` filter populating a request-scoped `PrincipalContext`; missing on mutating endpoints → 400.
- `OpenAccountService`/`Controller`, request/response DTOs, MapStruct mapper.
- Stub `CustomerPort` returning always-valid; bean in `config/`.
- Helm chart additions: Pub/Sub config (`account-service.events.topic`, `account-service.events.dlq-topic`) and credentials envs.
- Local-dev `docker-compose.yml` adds a Pub/Sub emulator; test profile binds a Testcontainers emulator.

### Libs

- `gradle/libs.versions.toml` aliases: `spring-cloud-gcp-pubsub` (or chosen Pub/Sub starter), `spring-boot-starter-aop`.

## Capabilities

### New Capabilities

- `idempotency`: header contract, record table, canonicalization, replay rules, cleanup, backlog gauge.
- `outbox-events`: outbox table, publisher with ordering keys, per-account `aggregate_seq_no`, envelope schema, DLQ, retention, consumer guidance, event-type catalog seeded with `account.opened`.

### Modified Capabilities

- `account-management`: adds Open requirement, Concurrency-lock requirement, seeded Lifecycle-transitions requirement (just "`OPEN` is the initial state"; freeze/close/PATCH add the rest later).

## Impact

- **Depends on** [add-list-accounts](../add-list-accounts/), [add-get-account](../add-get-account/), [add-account-scaffold](../add-account-scaffold/).
- **New modules**: `idempotency/`, `outbox/`, `openaccount/`.
- **New Flyway migrations**: `V002__idempotency_record.sql`, `V003__outbox.sql`.
- **New libs**: Pub/Sub starter, Spring Boot AOP.
- **Helm chart** gains Pub/Sub config + a secret reference for credentials.
- **Pub/Sub topology**: new topic `account.events.v1` and a DLQ topic, provisioned via existing infra tooling before deploy.
- **New Micrometer metrics**: `idempotency.replay.count`, `idempotency.cleanup.purged.count`, `idempotency.expired.backlog.gauge`, `outbox.lag.gauge`, `outbox.publish.duration`, `outbox.dlq.count`.
