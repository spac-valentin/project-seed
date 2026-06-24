## Context

This is the heaviest change in the plan. It's the first mutation, so it has to introduce idempotency, transactional outbox, Pub/Sub publication, pessimistic locking, and the `X-Principal` actor model — each a substantial piece of cross-cutting infrastructure. After this change, every subsequent mutating endpoint (freeze, close, PATCH, credit, debit, reversal) is a thin slice on top.

The endpoint itself is small: validate input, lock the (about-to-be-created) account, write the row, write the outbox event, commit, return `201`.

## Goals / Non-Goals

**Goals**

- Establish the idempotency contract (canonicalization + replay) airtight on day one — every later mutation reuses it.
- Establish the transactional-outbox contract with per-account ordering — every later event-emitting change plugs into it.
- Establish the pessimistic-lock + `next_event_seq` model — every later mutation reuses it.
- Accept `openingDeposit` in the request shape so the wire contract is stable, even though processing it is deferred to [add-credit-account](../add-credit-account/).

**Non-Goals**

- Authentication / authorization (gateway trust model; `X-Principal` is the contract).
- Customer integration (stub `CustomerPort` returns valid).
- Money movement (`openingDeposit` is stub-rejected here).

## Decisions

### D1. Idempotency canonicalization

`SHA-256(canonical_bytes)` where `canonical_bytes` is the request body serialized as UTF-8 JSON with:
- Object keys sorted lexicographically (recursive at every depth).
- No whitespace between tokens.
- Numbers preserved with original scale via `BigDecimal`.
- Strings with RFC 8259 minimum escapes.
- Arrays in declared order (order is semantic).
- Explicit `null` distinguished from missing.

Reference implementation: Jackson with `MapperFeature.SORT_PROPERTIES_ALPHABETICALLY=true`, `JsonInclude.Include.ALWAYS`, `DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS=true`, `JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN=true`.

**Why pinned.** Two correctly-implemented JSON parsers could disagree on `{"a":1,"b":2}` vs `{"b":2,"a":1}` — silently making a replay look like a new request.

### D2. Idempotency scope `(principal, idempotency_key)`, 24h TTL

- Header `Idempotency-Key: <opaque, ≤255 chars>`. Recommended UUID.
- Scope `(principal, idempotency_key)` — not `(account_id, key)` because at open time the account doesn't exist yet.
- TTL 24h from first request. Callers MUST NOT retry beyond TTL — surfaced in OpenAPI on every mutating endpoint.

### D3. Replay semantics

- Same key + `COMPLETED` + matching hash → cached `201` response.
- Same key + `COMPLETED` + differing hash → `422 IDEMPOTENCY_KEY_CONFLICT`.
- Same key + `IN_FLIGHT` → `409 IDEMPOTENCY_KEY_CONFLICT`.
- Missing/empty header → `400 IDEMPOTENCY_KEY_CONFLICT`.

### D4. Idempotency cleanup

Hourly `@Scheduled`, batched 1000 rows/iter. `idempotency.expired.backlog.gauge` sampled pre-run; WARN at `>100000` for two consecutive runs (operationally tunable).

### D5. Pessimistic locking — `SELECT … FOR UPDATE` on the account row

Every mutating operation (this one — even though the account doesn't exist yet, we lock the row via `INSERT … RETURNING` semantics or an immediate `SELECT FOR UPDATE` after insert — and all future mutations) takes the row lock, bumps `next_event_seq`, writes ledger / outbox / cached-balance, commits.

`lock_timeout = 5s` per connection (already configured in [add-list-accounts](../add-list-accounts/) §1.3). On timeout → `503 RESOURCE_BUSY` with `Retry-After: 1`.

**Alternatives considered.** (a) Optimistic locking with `@Version` — rejected: retry noise on hot accounts and complicates idempotency. (b) Serializable isolation — rejected: unpredictable serialization-failure rate.

**Why.** Money is the canonical case for pessimistic locking — correctness over throughput, contention bounded per account, short critical section.

### D6. Per-account event sequence `aggregate_seq_no`

The `account.next_event_seq` column (declared upfront in [add-list-accounts](../add-list-accounts/) D1) is bumped inside the locked critical section by every mutating operation; the assigned value becomes the outbox row's `aggregate_seq_no` and the envelope's `aggregateSeqNo`. Consumers process events for the same `aggregateId` in `aggregate_seq_no` order. This covers ledger AND lifecycle events; the ledger-chain `seq_no` (introduced in [add-credit-account](../add-credit-account/)) is a different concept used only for chain validation.

For open, `aggregate_seq_no = 1` (the first event for a newly-minted account). Subsequent events bump from there.

### D7. Outbox table + transactional emission

- Table written in the same DB TX as the state change.
- Schema: `(id UUID, event_type, schema_version SMALLINT, aggregate_id UUID NOT NULL, aggregate_seq_no BIGINT NOT NULL, payload jsonb, occurred_at, published_at NULL, attempt_count INT DEFAULT 0, last_error)`.
- `UNIQUE(aggregate_id, aggregate_seq_no)` guarantees per-account event-order uniqueness at the DB layer.
- Partial `INDEX(published_at, occurred_at) WHERE published_at IS NULL` for the poller.

### D8. Outbox publisher — ordering key + SKIP LOCKED + DLQ

- `@Scheduled` poller (200 ms default), batches up to 100 via `SELECT … FOR UPDATE SKIP LOCKED ORDER BY occurred_at, aggregate_seq_no`.
- Each message published with the row's `aggregate_id` as the Pub/Sub **ordering key** — subscribers with ordering-key delivery enabled observe per-account events in publish order without buffering.
- DLQ after `max-attempts` (default 8); 7-day retention via daily cleanup.
- `outbox.lag.gauge > 1000 for >5 min` documented alert default.

### D9. Event envelope

`{eventId: UUID, eventType, schemaVersion: int, aggregateId: UUID, aggregateSeqNo: long, occurredAt: Instant (ISO-8601, UTC), data: object}`. `eventId` is the outbox row's `id`; consumers dedupe on it. `schemaVersion` starts at 1; bumped on breaking changes.

### D10. Event-type catalog seeded with `account.opened`

`account.opened` payload includes `accountId`, `customerId`, `currency`, `displayName`, `overdraftLimitMinor`, `openedAt`, `actorId`. Future event types are added by future changes; the catalog is enforced as a sealed enum / compile-time check so unknown event types fail at compile time.

### D11. `X-Principal` actor model

The service does not authenticate. It reads `X-Principal: <id>` from every mutating request and stores it as `actor_id` on outbox events (and on ledger entries once they exist). Behind a trusted gateway in production; v1 hardening deferred (see [deferred notes §17](../../notes/account-service-deferred.md)). Missing header on mutating endpoints → `400`.

### D12. `openingDeposit` stub-reject

Accepted in the request shape (so the wire contract is locked) but the field is rejected at the controller boundary with a clear error code (`OPENING_DEPOSIT_NOT_YET_SUPPORTED`) until [add-credit-account](../add-credit-account/) lights up ledger machinery. The proposal text documents this so clients know exactly when the field becomes usable.

### D13. Customer integration — stub port

`CustomerPort.validate(customerId): boolean` always returns `true` in v1. Bean in `config/`. Real integration plugs in by swapping the bean without touching feature code.

## Risks / Trade-offs

- **Heavy change**: 3 capabilities touched, ~50 implementation tasks. *Mitigation*: every later mutation is thin because this change pre-pays the infrastructure cost.
- **`openingDeposit` stub-reject** is awkward for early clients. *Mitigation*: documented in OpenAPI; full support lands in [add-credit-account](../add-credit-account/).
- **Pessimistic locking on hot accounts** caps per-account throughput. *Mitigation*: short critical section, `lock_timeout` returns `RESOURCE_BUSY` rather than blocking forever.
- **At-least-once Pub/Sub delivery** → consumers may see duplicates. *Mitigation*: `eventId` in envelope, documented dedup contract.

## Migration Plan

Greenfield. `V002__idempotency_record.sql`, `V003__outbox.sql`. New Pub/Sub topics provisioned via existing infra tooling before deploy.

## Open Questions

- **Pub/Sub broker**: assumed Spring Cloud GCP Pub/Sub. Confirm before adding the `libs.versions.toml` entry.
- **DLQ topology**: one DLQ for all event types, or one per type? Default: one DLQ with `eventType` on attributes.
