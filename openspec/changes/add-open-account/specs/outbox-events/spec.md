## ADDED Requirements

### Requirement: Transactional outbox table

The system MUST persist outbound events in an `outbox` table written in the same database transaction as the underlying state change. The table MUST include at least: `id` (UUID), `event_type` (string), `schema_version` (smallint), `aggregate_id` (UUID, NOT NULL), `aggregate_seq_no` (long, NOT NULL — the per-account event sequence), `payload` (jsonb), `occurred_at` (`Instant`), `published_at` (`Instant`, nullable), `attempt_count` (int, default `0`), `last_error` (text, nullable). A `UNIQUE(aggregate_id, aggregate_seq_no)` constraint MUST exist. An index `(published_at, occurred_at) WHERE published_at IS NULL` MUST exist to support the poller.

#### Scenario: Outbox row inserted in same TX

- **WHEN** an account open succeeds
- **THEN** the corresponding `outbox` row is present immediately after the transaction commits

#### Scenario: No outbox row on failed transaction

- **WHEN** the open transaction rolls back
- **THEN** no `outbox` row exists for that operation

### Requirement: Event envelope

The system MUST publish every event with the envelope schema `{eventId: UUID, eventType: string, schemaVersion: int, aggregateId: UUID, aggregateSeqNo: long, occurredAt: Instant (ISO-8601, UTC), data: object}`. `eventId` MUST be the outbox row's `id`. `aggregateSeqNo` MUST be the outbox row's `aggregate_seq_no` — strictly monotonic per `aggregateId`, covering both ledger AND lifecycle events (this change seeds with `account.opened`; subsequent changes extend the catalog).

#### Scenario: Envelope present on every event

- **WHEN** any event is published
- **THEN** the message body contains all envelope fields and the type-specific `data`

#### Scenario: Initial schema version

- **WHEN** the v1 service publishes any event
- **THEN** `schemaVersion = 1`

### Requirement: Per-account event sequence

The system MUST assign each outbox row a per-account monotonic `aggregate_seq_no` by reading and incrementing `account.next_event_seq` inside the same `SELECT … FOR UPDATE` critical section that the mutating operation holds. The first event for an account MUST carry `aggregate_seq_no = 1`. Subsequent events for that account MUST carry strictly increasing values without gaps within the lifetime of the service (Pub/Sub-level gaps from at-least-once delivery are a consumer concern).

#### Scenario: First event has aggregate_seq_no = 1

- **WHEN** a freshly-opened account emits its first event
- **THEN** the outbox row has `aggregate_seq_no = 1` and `account.next_event_seq` is now `2`

### Requirement: Event types catalog (seeded)

The system MUST emit, and the outbox MUST recognize, only the event types declared in the catalog. This change seeds the catalog with `account.opened`. Subsequent changes extend the catalog with additional types (freeze, close, PATCH, credit, etc.). Any other event type emitted by service code MUST be rejected at the application layer (sealed enum / compile-time check).

#### Scenario: Unknown event type rejected

- **WHEN** application code attempts to enqueue an event whose `eventType` is not in the catalog
- **THEN** the enqueue is rejected (compile-time via the sealed type if expressible; otherwise at runtime with a descriptive exception)

### Requirement: Pub/Sub publisher with ordering key

The system MUST run an `@Scheduled` poller with configurable fixed delay (default `200 ms`) that selects unpublished outbox rows in batches of up to `100` using `SELECT … FOR UPDATE SKIP LOCKED ORDER BY occurred_at, aggregate_seq_no`, publishes them to the configured Pub/Sub topic with the row's `aggregate_id` as the message **ordering key**, and on success sets `published_at = NOW()`. On publish failure the publisher MUST increment `attempt_count`, record `last_error`, and leave `published_at` NULL.

#### Scenario: Successful publish marks row

- **WHEN** the poller successfully publishes a row
- **THEN** the row has `published_at != NULL` and `attempt_count` reflects attempts including the successful one

#### Scenario: Ordering key set on every message

- **WHEN** the poller publishes any outbox row
- **THEN** the Pub/Sub message metadata records `ordering_key = aggregate_id`

#### Scenario: Skip-locked enables horizontal scale

- **WHEN** two poller instances run concurrently
- **THEN** each instance acquires a disjoint set of rows; no row is published twice

### Requirement: Dead-letter queue after exhausted retries

The system MUST publish events whose `attempt_count` reaches a configurable maximum (default `8`) to a separate DLQ topic with the same envelope plus message attributes `dlqReason` and `lastError`. After successful DLQ publication, the system MUST set `published_at = NOW()` on the outbox row.

#### Scenario: DLQ after eight failed attempts

- **WHEN** an event has failed publishing `8` times
- **THEN** the next attempt routes the event to the DLQ topic and the outbox row is marked published; `outbox.dlq.count` increments with the `event_type` tag

### Requirement: Consumer guidance for ordering and dedup

The system's published consumer documentation MUST state:

- Delivery is at-least-once; consumers MUST dedupe on `eventId`.
- Per-account events are ordered when subscribers enable ordering-key delivery (e.g., GCP Pub/Sub `enable_message_ordering`).
- On a gap in `aggregateSeqNo` for an `aggregateId`, consumers SHOULD buffer briefly for the missing event, then fall back to the REST API to resync.
- Cross-account ordering is NOT guaranteed.

#### Scenario: Retry uses same eventId

- **WHEN** the publisher retries an event after a transient failure
- **THEN** the published `eventId` is unchanged

### Requirement: Retention and cleanup

The system MUST run an `@Scheduled` retention job daily that deletes outbox rows where `published_at IS NOT NULL AND published_at < NOW() - INTERVAL '7 days'`. Deletions MUST be batched.

#### Scenario: Old published rows pruned

- **WHEN** the retention job runs and rows older than 7 days exist
- **THEN** those rows are deleted; rows within 7 days remain

### Requirement: Outbox lag metric

The system MUST expose a Micrometer gauge `outbox.lag.gauge` reflecting the count of unpublished outbox rows. The gauge MUST be sampled at a configurable interval (default `10 s`). The default alert threshold (`gauge > 1000 for >5 minutes`) MUST be documented in the runbook.

#### Scenario: Gauge reflects backlog

- **WHEN** there are `N` rows with `published_at IS NULL`
- **THEN** the gauge value equals `N` at the next sample

### Requirement: `account.opened` event

The system MUST emit `account.opened` to the outbox in the same database transaction as the account row insert. The event payload MUST include `accountId`, `customerId`, `currency`, `displayName`, `overdraftLimitMinor`, `openedAt`, and `actorId` (from the `X-Principal` header).

#### Scenario: Open emits account.opened

- **WHEN** an account is created via `POST /api/v1/accounts`
- **THEN** the outbox contains exactly one row with `event_type=account.opened`, `aggregate_id=<the new account's id>`, `aggregate_seq_no=1`, and a payload containing the fields listed above
