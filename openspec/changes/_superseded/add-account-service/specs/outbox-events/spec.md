## ADDED Requirements

### Requirement: Transactional outbox table

The system MUST persist outbound events in an `outbox` table written in the same database transaction as the underlying state change. The table MUST include at least: `id` (UUID), `event_type` (string), `schema_version` (smallint), `aggregate_id` (UUID), `aggregate_seq_no` (long, NOT NULL — per-account event sequence, see "Per-account ordering guarantee"), `payload` (jsonb), `occurred_at` (`Instant`), `published_at` (`Instant`, nullable), `attempt_count` (int, default `0`), `last_error` (text, nullable). A `UNIQUE (aggregate_id, aggregate_seq_no)` constraint MUST exist to guarantee per-account event-order uniqueness. An index `(published_at, occurred_at) WHERE published_at IS NULL` MUST exist to support the poller.

#### Scenario: Outbox row inserted in same TX as ledger row

- **WHEN** a credit succeeds
- **THEN** the corresponding `outbox` row is present immediately after the transaction commits

#### Scenario: No outbox row on failed transaction

- **WHEN** a credit transaction rolls back
- **THEN** no `outbox` row exists for that operation

### Requirement: Event envelope

The system MUST publish every event with the envelope schema `{eventId: UUID, eventType: string, schemaVersion: int, aggregateId: UUID, aggregateSeqNo: long, occurredAt: Instant (ISO-8601, UTC), data: object}`. `eventId` MUST be the outbox row's `id`. `aggregateSeqNo` MUST be the outbox row's `aggregate_seq_no` and is the per-account event-order sequence (strictly monotonic per `aggregateId`, covering both ledger and lifecycle events). The `data` payload MUST match the per-type schema defined by the consuming capabilities (`account-management`, `ledger`, `overdraft-interest`). For ledger events (`account.credited`, `account.debited`, `account.reversed`, `account.interest_charged`, `account.reversal_overdraft_breach`) the `data` payload MUST include the ledger row's `seqNo` (the per-account ledger-chain sequence) so consumers can reconstruct ledger order if needed; this is distinct from the envelope's `aggregateSeqNo`.

#### Scenario: Envelope present on every event

- **WHEN** any event is published
- **THEN** the message body contains all envelope fields and the type-specific `data`

#### Scenario: Initial schema version

- **WHEN** the v1 service publishes any event
- **THEN** `schemaVersion = 1`

### Requirement: Event types catalog

The system MUST emit, and the outbox MUST recognize, the following `eventType` values: `account.opened`, `account.frozen`, `account.unfrozen`, `account.closed`, `account.closed_with_residual`, `account.credited`, `account.debited`, `account.reversed`, `account.reversal_overdraft_breach`, `account.interest_charged`, `account.overdraft_limit_changed`, `account.display_name_changed`. Any other event type emitted by service code MUST be rejected at the application layer. `account.closed_with_residual` is emitted when a post-close reversal leaves a `CLOSED` account with a non-zero balance (see `ledger` capability, "Reversal operation"). `account.reversal_overdraft_breach` is emitted when a reversal pushes `balanceAfterMinor` below `-overdraftLimitMinor`.

#### Scenario: Unknown event type rejected

- **WHEN** application code attempts to enqueue an event whose `eventType` is not in the catalog
- **THEN** the enqueue is rejected (compile-time if expressible via a sealed enum; otherwise at runtime with a descriptive exception)

### Requirement: Pub/Sub publisher

The system MUST run an `@Scheduled` poller with a configurable fixed delay (default `200 ms`) that selects unpublished outbox rows in batches of up to `100` using `SELECT … FOR UPDATE SKIP LOCKED ORDER BY occurred_at, aggregate_seq_no`, publishes them to the configured Pub/Sub topic with the row's `aggregate_id` as the message **ordering key**, and on success sets `published_at = NOW()`. The ordering-key guarantees that Pub/Sub delivers messages with the same `aggregate_id` to each subscriber in publish order, which combined with the per-account `aggregate_seq_no` gives consumers a total per-account order without buffering. On publish failure the publisher MUST increment `attempt_count`, record `last_error`, and leave `published_at` NULL.

#### Scenario: Successful publish marks row

- **WHEN** the poller successfully publishes a row
- **THEN** the row has `published_at != NULL` and `attempt_count` reflects the number of attempts including the successful one

#### Scenario: Skip-locked enables horizontal scale

- **WHEN** two poller instances run concurrently
- **THEN** each instance acquires a disjoint set of rows via `FOR UPDATE SKIP LOCKED`; no row is published twice in the same poll cycle

### Requirement: Dead-letter queue after exhausted retries

The system MUST publish events whose `attempt_count` reaches a configurable maximum (default `8`) to a separate DLQ topic with the same envelope plus message attributes `dlqReason` and `lastError`. After successful DLQ publication, the system MUST set `published_at = NOW()` on the outbox row to remove it from the main poll cycle.

#### Scenario: DLQ after eight failed attempts

- **WHEN** an event has failed publishing `8` times
- **THEN** the next attempt routes the event to the DLQ topic and the outbox row is marked published

#### Scenario: DLQ metric incremented

- **WHEN** an event is sent to the DLQ
- **THEN** the `outbox.dlq.count` metric is incremented with an `event_type` tag

### Requirement: Per-account ordering guarantee

The system MUST guarantee that events for the same `aggregateId` carry strictly monotonically increasing `aggregateSeqNo` values. The sequence is assigned inside the locked critical section (`SELECT … FOR UPDATE` on `account`) by reading and incrementing `account.next_event_seq`, and it covers every event type emitted for the account — ledger events AND lifecycle events (freeze, unfreeze, close, opened, PATCH events) — so consumers can totally order an account's event stream from a single field. The publisher MUST `ORDER BY occurred_at, aggregate_seq_no` within a batch so that publish order reflects insertion order within an account. Cross-account ordering is NOT guaranteed.

#### Scenario: Two events for one account

- **WHEN** an account receives two credits sequentially
- **THEN** the two `account.credited` events carry `aggregateSeqNo` values in increasing order

#### Scenario: Lifecycle event ordered relative to ledger events

- **WHEN** an account receives a credit, is then frozen, then receives another credit
- **THEN** the three events (`account.credited`, `account.frozen`, `account.credited`) carry strictly increasing `aggregateSeqNo` values reflecting the order of the underlying mutations

#### Scenario: Cross-account ordering not guaranteed

- **WHEN** events are emitted for different accounts in mixed order
- **THEN** the consumer MUST NOT rely on cross-account ordering and the service MUST NOT promise it

### Requirement: Consumer-side dedup contract

The system's published documentation MUST state that delivery is at-least-once and that consumers MUST dedupe on `eventId`. The `eventId` MUST be globally unique and stable across retries.

#### Scenario: Retry uses same `eventId`

- **WHEN** the publisher retries an event after a transient failure
- **THEN** the published `eventId` is unchanged

### Requirement: Consumer guidance for ordering and gap handling

The system's published consumer documentation MUST state:

- Delivery is at-least-once; consumers MUST dedupe on `eventId`.
- Per-account events are ordered when subscribers enable ordering-key delivery (e.g., GCP Pub/Sub's `enable_message_ordering`). Consumers SHOULD enable it.
- On a gap in `aggregateSeqNo` for an `aggregateId` (consumer expects `seq=N`, receives `seq=N+1` first), consumers SHOULD buffer briefly (seconds) for the in-flight delivery of `seq=N`. Persistent gaps SHOULD be resolved by querying `GET /accounts/{id}/entries?cursor=...` for ledger events or `GET /accounts/{id}` for current state.
- Cross-account ordering is NOT guaranteed; consumers that need cross-account ordering MUST use `occurredAt` (best-effort) or a downstream sequencer.

#### Scenario: Consumer sees a gap

- **WHEN** a consumer's per-account cursor expects `aggregateSeqNo = 5` for an `aggregateId` but receives `aggregateSeqNo = 6` first
- **THEN** per the documented contract, the consumer buffers, allows in-flight retries to deliver `seq=5`, processes events in order, and on persistent gap falls back to the REST API to resync

### Requirement: Retention and cleanup

The system MUST run an `@Scheduled` retention job (e.g., daily) that deletes outbox rows where `published_at IS NOT NULL AND published_at < NOW() - INTERVAL '7 days'`. Deletions MUST be batched.

#### Scenario: Old published rows pruned

- **WHEN** the retention job runs and rows older than 7 days exist
- **THEN** those rows are deleted; rows whose `published_at` is within 7 days remain

### Requirement: Outbox lag metric

The system MUST expose a Micrometer gauge `outbox.lag.gauge` reflecting the current count of unpublished outbox rows. The gauge MUST be sampled at a configurable interval (default `10 s`). A default alerting threshold of `gauge > 1000 for >5 minutes` is RECOMMENDED in deployment runbooks; sustained backlog above the threshold indicates publisher health degradation (Pub/Sub outage, broker auth failure, sustained transient retries) and SHOULD page on-call. Operators MAY tune the threshold to deployment-specific traffic patterns.

#### Scenario: Gauge reflects backlog

- **WHEN** there are `N` rows with `published_at IS NULL`
- **THEN** the gauge value equals `N` at the next sample
