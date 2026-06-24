## Why

Every feature change in `account-service` that mutates state emits events for downstream consumers (payments, statements, fraud, accounting). Reliable event emission requires a transactional outbox — events written in the same DB transaction as the state change, then forwarded by a poller to Pub/Sub with at-least-once delivery and a DLQ. Establishing this contract before feature changes lets every feature plug into a stable, ordered event stream.

## What Changes

- `outbox` table written in the same DB transaction as state changes.
- `@Scheduled` Pub/Sub publisher batching up to 100 rows via `SELECT … FOR UPDATE SKIP LOCKED ORDER BY occurred_at, aggregate_seq_no`.
- Publisher emits each message with `aggregate_id` as the Pub/Sub ordering key so subscribers with ordering-key delivery enabled observe per-account events in publish order without buffering.
- Per-account event sequence `aggregate_seq_no`, bumped inside the locked critical section of every account mutation, gives consumers a single field for ordering all events for an account (ledger and lifecycle alike).
- DLQ topic for events that exhaust retries (default 8 attempts).
- Event envelope: `{eventId, eventType, schemaVersion, aggregateId, aggregateSeqNo, occurredAt, data}`. Consumers dedupe on `eventId`.
- Event-type catalog (12 types): `account.opened`, `account.frozen`, `account.unfrozen`, `account.closed`, `account.closed_with_residual`, `account.credited`, `account.debited`, `account.reversed`, `account.reversal_overdraft_breach`, `account.interest_charged`, `account.overdraft_limit_changed`, `account.display_name_changed`.
- 7-day post-publish retention; daily cleanup job.
- `outbox.lag.gauge` with default alert threshold `>1000 for >5 min`.
- Consumer-guidance contract (at-least-once, dedupe-on-`eventId`, enable ordering keys, gap-buffer pattern).

## Capabilities

### New Capabilities

- `outbox-events`: outbox table, transactional-emission contract, ordering-key publishing, per-account event sequence, DLQ, retention, lag metric, consumer guidance.

## Impact

- **New cross-cutting infrastructure** under `services/account-service/outbox/`.
- **New Flyway migration** `V00x__outbox.sql` (numbering coordinated with other migrations).
- **New `libs.versions.toml` entries**: `spring-cloud-gcp-pubsub` (or chosen Pub/Sub starter), `spring-boot-starter-aop`.
- **Local-dev `docker-compose.yml`** gains a Pub/Sub emulator under `services/account-service/local-dev/`; test profile gains a Testcontainers emulator binding.
- **New Micrometer metrics**: `outbox.lag.gauge`, `outbox.publish.duration`, `outbox.dlq.count`.
- **New Pub/Sub topic** `account.events.v1` and a DLQ topic, provisioned via existing infra tooling before the first deploy.
- Subsequent feature changes (`add-account-management`, `add-ledger`, `add-overdraft-interest`) emit their events through the contract introduced here. Each of those changes contributes additional event-type entries to its own spec but does not modify this capability's contract.
