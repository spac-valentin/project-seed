## Context

Every feature change in `account-service` that mutates state emits events for downstream consumers. The outbox pattern is the standard mechanism for transactional event emission: events written in the same DB transaction as the state change, then forwarded asynchronously. This change introduces the outbox contract: schema, publisher, ordering guarantees, DLQ, retention, consumer guidance.

## Goals / Non-Goals

**Goals**

- Transactional consistency: an event is published if and only if its state change committed.
- Per-account event ordering for consumers without requiring application-side buffering.
- At-least-once delivery semantics with a documented dedup contract.
- A DLQ for events that fail repeatedly so the main queue stays unblocked.
- Operational visibility (lag gauge, DLQ counter, publish duration histogram).

**Non-Goals**

- Exactly-once delivery (Pub/Sub does not provide it; consumers dedupe on `eventId`).
- Cross-account ordering guarantees (consumers that need it use `occurredAt` best-effort or a downstream sequencer).
- Multi-tenant scoping (single-tenant in v1; deferred).

## Decisions

### D1. Outbox table + transactional emission

- `outbox` table written in the same DB transaction as state changes.
- Schema: `(id UUID, event_type, schema_version, aggregate_id UUID, aggregate_seq_no BIGINT NOT NULL, payload jsonb, occurred_at, published_at NULL, attempt_count INT DEFAULT 0, last_error)`.
- `UNIQUE(aggregate_id, aggregate_seq_no)` guarantees per-account event-order uniqueness at the DB layer.
- Partial `INDEX(published_at, occurred_at) WHERE published_at IS NULL` supports the poller.

**Alternatives considered.** (a) Debezium / CDC — rejected: runtime dependency, breaks the "service owns its events" invariant. (b) Direct publish at end-of-handler — rejected: not transactionally consistent (publish without commit, or commit without publish).

### D2. Per-account event sequence (`aggregate_seq_no`)

Assigned inside the `SELECT … FOR UPDATE` critical section that locks the account row (the lock itself is established by [add-account-management](../add-account-management/), with the per-account counter `account.next_event_seq` introduced there). Every event for an account gets the next number, covering both ledger events (`account.credited`, `.debited`, `.reversed`, `.interest_charged`, `.reversal_overdraft_breach`) and lifecycle events (`account.opened`, `.frozen`, `.unfrozen`, `.closed`, `.closed_with_residual`, `.overdraft_limit_changed`, `.display_name_changed`). Consumers process events for the same `aggregateId` in `aggregate_seq_no` order.

This is **separate** from the ledger-chain `seq_no` introduced in [add-ledger](../add-ledger/), which exists only for chain-integrity validation (ledger rows are consecutive; lifecycle events don't consume ledger `seq_no` values).

### D3. Publisher + ordering keys

- `@Scheduled` poller, default `200 ms` fixed delay.
- Batches up to `100` rows via `SELECT … FOR UPDATE SKIP LOCKED ORDER BY occurred_at, aggregate_seq_no` (enables horizontal scale when multiple publisher instances run).
- Each message is published with `aggregate_id` as the Pub/Sub **ordering key**, so subscribers with ordering-key delivery enabled observe per-account events in publish order without buffering.
- On success: `published_at = NOW()`.
- On failure: `attempt_count++`, `last_error` recorded, `published_at` stays NULL.

### D4. Event envelope

`{eventId: UUID, eventType: string, schemaVersion: int, aggregateId: UUID, aggregateSeqNo: long, occurredAt: Instant (ISO-8601, UTC), data: object}`. `eventId` is the outbox row's `id`. For ledger events, the `data` payload includes the ledger row's `seqNo` so consumers can reconstruct ledger order if needed — distinct from the envelope's `aggregateSeqNo`.

### D5. Event-type catalog

Catalog of 12 valid `eventType` values: `account.opened`, `account.frozen`, `account.unfrozen`, `account.closed`, `account.closed_with_residual`, `account.credited`, `account.debited`, `account.reversed`, `account.reversal_overdraft_breach`, `account.interest_charged`, `account.overdraft_limit_changed`, `account.display_name_changed`. Any other event type emitted by service code MUST be rejected at the application layer (sealed enum / compile-time check).

### D6. DLQ after exhausted retries

After `max-attempts` (default `8`), the event is published to a separate DLQ topic with the same envelope plus message attributes `dlqReason` and `lastError`. After successful DLQ publication, `published_at` is set to a sentinel to remove the row from the main poll cycle.

### D7. Retention and cleanup

`@Scheduled` daily job deletes rows where `published_at < NOW() - 7d`, batched. The 7-day window covers the normal investigation horizon; longer-term audit history lives in the ledger, not the outbox.

### D8. Consumer guidance

- Delivery is at-least-once; consumers MUST dedupe on `eventId`.
- Per-account events are ordered when subscribers enable ordering-key delivery (e.g., GCP Pub/Sub `enable_message_ordering`).
- On a gap in `aggregateSeqNo` for an `aggregateId`, consumers SHOULD buffer briefly (seconds) for the in-flight delivery; persistent gaps SHOULD be resolved by querying the service's REST API.
- Cross-account ordering is NOT guaranteed.

### D9. Observability

- `outbox.lag.gauge` (gauge, no labels) — unpublished count, sampled every 10s. Default alert: `>1000 for >5 min` pages on-call.
- `outbox.publish.duration` (histogram, tags `event_type`, `outcome`).
- `outbox.dlq.count` (counter, tag `event_type`).

## Risks / Trade-offs

- **At-least-once delivery** → consumers may see duplicates. *Mitigation*: `eventId` in envelope, documented dedup contract.
- **Outbox poller single-instance** by default could become a bottleneck. *Mitigation*: `SELECT … FOR UPDATE SKIP LOCKED` already enables horizontal scale; ops can run more instances when needed.
- **Per-account ordering depends on Pub/Sub ordering-key support**. Consumers that don't enable it will see best-effort order. *Mitigation*: documented in consumer guidance; gap-buffer pattern compensates.

## Migration Plan

Greenfield. New Pub/Sub topic `account.events.v1` and a DLQ topic provisioned via existing infra tooling before the first deploy. Schema evolution policy: additive-only within `schemaVersion = 1` of every event type; breaking changes bump to `schemaVersion = 2` and publish on a new topic suffix.

## Open Questions

- **Pub/Sub broker**: design assumes Spring Cloud GCP Pub/Sub. Confirm before adding the `libs.versions.toml` entry.
- **DLQ topology**: one DLQ topic for all event types, or one per event type? Default: one DLQ topic with `eventType` on message attributes for filtering.
- **Outbox publisher horizontal scale**: when do we run multiple replicas? Default: single instance until `outbox.lag.gauge` p99 exceeds a threshold to be determined operationally.
