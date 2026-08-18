# Dimension catalog

Read only the sections selected in Step 1. Each section has: what it protects, probe questions, defects with recognisable signatures, and search patterns for finding them in code.

**Contents**
1. [Performance & scalability](#1-performance--scalability)
2. [Reliability & fault tolerance](#2-reliability--fault-tolerance)
3. [Data correctness & consistency](#3-data-correctness--consistency)
4. [Security & privacy](#4-security--privacy)
5. [Observability](#5-observability)
6. [Operability & deployability](#6-operability--deployability)
7. [Cost & efficiency](#7-cost--efficiency)
8. [Maintainability & testability](#8-maintainability--testability)
9. [Compatibility & evolution](#9-compatibility--evolution)
10. [Accessibility, i18n & UX-adjacent](#10-accessibility-i18n--ux-adjacent)

---

## 1. Performance & scalability

**Protects:** the system's behaviour as volume grows, and the user's experience under normal and peak load.

**Probes**
- What's the latency budget, and where does this change spend it? Sum the outbound calls — a handler with four sequential 200ms calls cannot meet a 500ms p99.
- What's the growth curve? Cost per request constant in table size, or linear? Linear-in-rows inside a per-request path is the classic time bomb.
- What is the largest input the caller can supply, and what happens at that size? If there's no cap, the answer is "whatever the caller feels like".
- Where's the concurrency limit — thread pool, connection pool, worker count — and is it smaller or larger than the downstream's capacity?
- What happens past capacity: queue (latency grows unboundedly), shed (fast failure), or fall over?

**Defects and signatures**
- **N+1** — a query or remote call inside a loop over results of another query. Signature: `for (X x : xs) { repo.findBy...(x.getId()) }`.
- **Unbounded result set** — a finder with no limit, a `SELECT *` without pagination, a `list()` API with no page size cap or a cap the client controls.
- **Missing index** — a new query predicate or join key with no supporting index; or an index that exists but can't be used because of a function on the column, a leading-wildcard `LIKE`, or a type mismatch.
- **Pool starvation** — long-held connections (external call inside a transaction, or inside a `@Transactional` method), pool size smaller than the thread count, or a nested acquire.
- **Chatty serial calls** — independent calls made sequentially that could be concurrent.
- **Work in the request path** that belongs in a job — report generation, image processing, bulk email, full-table aggregation.
- **Cache without bounds** — an in-memory map that only grows; a cache keyed on something high-cardinality.

**Search patterns**
```
# N+1 and loops over remote calls
rg -n 'for\s*\(' --glob '*.java' -A5 | rg -i 'repository|repo\.|client\.|restTemplate|webClient'
# missing pagination
rg -n 'findAll\(|SELECT \*' 
# transactions spanning I/O
rg -n -B3 -A15 '@Transactional' --glob '*.java' | rg -i 'http|client|kafka|send|s3|rest'
# pool config
rg -n 'maximum-pool-size|maxPoolSize|pool_size|max_connections|hikari'
```
Then check the DB: does an index exist for the new predicate, and does `EXPLAIN` actually use it?

---

## 2. Reliability & fault tolerance

**Protects:** correct behaviour when something the code depends on is slow, down, or lying.

**Probes**
- For each new outbound call: what happens if it takes 30s? If it returns 500? If it succeeds but the response is garbage? If it succeeds and *then* the process crashes before committing?
- Is the operation idempotent? If a retry (client, proxy, queue, or human) reissues it, what breaks?
- Can the feature fail without taking the whole request down — is there a degraded mode?
- What's the blast radius of this dependency being down for an hour: this feature, this endpoint, or every request in the pool?

**Defects and signatures**
- **No timeout** — the single most common production-severity NFR defect. Default HTTP client timeouts are often infinite. A call with no timeout under a slow dependency exhausts the thread pool and takes down unrelated endpoints.
- **Retry without idempotency** — retries on a non-idempotent write cause duplicates. Especially dangerous combined with a client-side retry *and* a proxy retry, which multiply.
- **Retry without backoff** — immediate retry storms turn a blip into an outage by hammering a recovering dependency.
- **Retrying non-retryable errors** — retrying a 400 or a validation failure just wastes budget.
- **Dual write** — writing to the database and publishing an event as two separate operations with no outbox or transactional guarantee; a crash between them loses the event silently.
- **Swallowed exception** — `catch (Exception e) { log.error(...) }` that lets the caller believe the operation succeeded.
- **No dead-letter path** — a consumer that fails a message and either loses it or redelivers forever (poison message blocks the partition).
- **Unbounded in-flight state** — a request that stores something in memory awaiting a callback that may never arrive.
- **Startup coupling** — service refuses to start if a non-critical dependency is unavailable, turning a partial outage into a total one.

**Search patterns**
```
rg -n 'HttpClient|RestTemplate|WebClient|OkHttp|requests\.(get|post)|axios|fetch\('   # then check each for a timeout
rg -n 'timeout|connectTimeout|readTimeout|SO_TIMEOUT|ConnectTimeout'
rg -n '@Retryable|retry|backoff|Resilience4j|CircuitBreaker'
rg -n 'catch\s*\((Exception|Throwable)' -A3
rg -n 'idempoten|dedup|Idempotency-Key|exactly.once|outbox'
```

---

## 3. Data correctness & consistency

**Protects:** the invariant that what's stored matches what happened.

**Probes**
- Where are the transaction boundaries, and does every set of writes that must be atomic sit inside one?
- Delivery semantics: at-most-once, at-least-once, or effectively-once? If the code assumes exactly-once, it's wrong — ask what makes the consumer idempotent instead.
- Does ordering matter? If so, what guarantees it — partition key, sequence number, version column? Ordering assumptions that hold in test and break under parallel consumers are common.
- What happens to late-arriving, out-of-order, and duplicate records?
- Concurrent update: two writers on the same row — last-write-wins, optimistic lock, or silent lost update?
- Schema evolution: can old readers handle the new data and new readers handle the old data? What's the backfill plan, and is it re-runnable?
- Is the transform deterministic — does re-running it over the same input produce the same output? Non-deterministic transforms make backfills unverifiable.

**Defects and signatures**
- **Read-modify-write without a lock or version** — classic lost update.
- **Transaction boundary too narrow** — related writes in separate transactions, so a failure leaves a half-state.
- **Transaction boundary too wide** — external I/O inside a transaction (see §1 pool starvation), or a transaction spanning a user's think time.
- **`MERGE`/upsert keyed on a non-unique column** — silently multiplies rows.
- **SCD2 / historical model with overlapping validity windows** or no closing of the prior record.
- **Timezone and boundary bugs** — naive timestamps, `DATE` comparisons across timezone-shifted sources, day-boundary windows that drop or double-count edge rows, DST.
- **Non-re-runnable backfill** — insert-only backfill that duplicates on the second run; the second run always happens.
- **Silent truncation / type coercion** on load — string into a shorter column, numeric precision loss, a nullable source column into a non-nullable target with a default that looks like real data.
- **No reconciliation** — no count or checksum comparison between source and destination, so drift is discovered by a user rather than a check.

**Search patterns**
```
rg -n '@Transactional|BEGIN|COMMIT|session\.begin|db\.transaction'
rg -n '@Version|optimistic|SELECT .* FOR UPDATE|version\s*='
rg -n 'MERGE INTO|INSERT .*ON CONFLICT|upsert|ON DUPLICATE KEY'
rg -n 'now\(\)|CURRENT_TIMESTAMP|LocalDateTime\.now|datetime\.now'  # naive time without zone
rg -n 'INSERT INTO' --glob '*.sql'  # check each for re-runnability
```

---

## 4. Security & privacy

**Protects:** confidentiality, integrity, and the organisation's ability to survive an incident.

**Probes**
- Who is allowed to call this? Where is that enforced — and is it enforced on the *object*, not just the route? An authenticated user reaching another tenant's record is the most common real-world API vulnerability.
- Are inputs validated at the trust boundary, with an allow-list rather than a deny-list?
- Does this change move PII somewhere new — a log, a cache, an analytics event, a third party, a lower environment? Each of those is a new place it must be deleted from.
- Where do secrets live, and does anything new get logged that shouldn't be?
- Is there an audit trail for privileged or destructive actions?

**Defects and signatures**
- **Missing object-level authorization** — `findById(id)` where `id` comes from the request and ownership is never checked.
- **SQL injection** — string-concatenated or f-string SQL. Especially common in dynamic filter builders and in generated warehouse SQL.
- **Secrets in code or config** — keys, tokens, connection strings committed; or read from env but echoed in a startup log.
- **PII in logs** — logging whole request/response objects, or a `toString()` that includes email, phone, tokens.
- **Overly broad IAM/DB grants** — a service account with write where it needs read, or a shared account across services so actions can't be attributed.
- **Missing rate limiting** on anything unauthenticated or expensive.
- **Unsafe deserialization / SSRF** — user-supplied URL fetched server-side; user-supplied class name or template.
- **Data in lower environments** — production data copied to staging without masking.

**Search patterns**
```
rg -n 'password|secret|api[_-]?key|token|BEGIN (RSA|PRIVATE)' --glob '!*test*'
rg -n 'createQuery\(.*\+|executeQuery\(.*\+|f"SELECT|\.format\(.*SELECT|`SELECT.*\$\{'
rg -n '@PreAuthorize|@Secured|hasRole|authorize|checkPermission|current_user'
rg -n 'log\.(info|debug).*\b(user|request|payload|body|email|token)\b'
rg -n 'permitAll|AllowAnonymous|csrf\(\)\.disable|verify=False|InsecureSkipVerify'
```

---

## 5. Observability

**Protects:** the ability to answer "is it working?" and "why not?" without redeploying.

**Probes**
- If this breaks at 3am, what does the on-call person see first? If the answer is "a customer ticket", that's a Major finding on its own.
- Are the RED signals present for a request path (rate, errors, duration) or USE for a resource (utilisation, saturation, errors)? For a pipeline: freshness lag, row counts in/out, failure count.
- Does a request carry a correlation ID end-to-end, including across the async boundary? Correlation almost always breaks at the queue.
- Are logs structured and queryable by the field you'd actually search on (tenant, job id, entity id), or are they interpolated prose?
- Is there an alert, and does it have a documented action?
- Can you tell the difference between "processed zero rows because there were zero rows" and "processed zero rows because it silently failed"? Success-with-no-work and failure look identical in most job logs.

**Defects and signatures**
- Logging only on the failure path, so there's no evidence of normal behaviour to compare against.
- `catch` blocks that log without the exception object or without context identifiers.
- Metrics with unbounded label cardinality (user id, request id as a label) — this breaks the metrics backend, and it's expensive.
- No metric on the new dependency's error rate and latency.
- Alert on CPU rather than on the symptom users feel.
- Health check that returns 200 without checking anything the service actually needs.

**Search patterns**
```
rg -n 'log\.(error|warn)' -A2 | rg -v 'e\)|exception|err'   # logs dropping the cause
rg -n 'Counter|Timer|Gauge|micrometer|prometheus|statsd|histogram'
rg -n 'traceId|correlationId|requestId|MDC\.|X-Request-Id'
rg -n 'health|readiness|liveness|actuator'
```

---

## 6. Operability & deployability

**Protects:** the ability to ship, roll back, and run the thing.

**Probes**
- How does this get rolled back? If a migration is involved, is the *deploy* order safe — old code must tolerate the new schema, since both run simultaneously during rollout.
- Is the migration expand-contract (add nullable → backfill → dual-write → switch reads → drop) or does it rename/drop in one step? One-step destructive changes are Blockers by default.
- Will the migration lock a hot table? A blocking `ALTER` on a large table is an outage.
- Is new behaviour behind a flag, and can the flag be flipped without a deploy?
- Does it need new config, secrets, or infra in every environment — and is that captured anywhere other than the person's memory?
- Is startup safe: does it validate its config at boot and fail loudly, or discover a missing value on first request at 2am?
- If it holds state: backup, restore *tested*, retention, and a documented RPO/RTO.
- Where's the runbook entry for the alert this adds?

**Defects and signatures**
- Migration and code change in a single deploy with no compatibility window.
- `DROP COLUMN` / `RENAME` in the same release that stops writing to it.
- Config read via `System.getenv` deep in a code path rather than validated at startup.
- Manual steps required at deploy time, documented only in a PR comment.
- No way to reprocess: a job that can only run for "now" and cannot be pointed at a past window.
- Cron with no overlap protection — a slow run overlapping the next one.

**Search patterns**
```
rg -n 'ALTER TABLE|DROP COLUMN|RENAME|CREATE INDEX' --glob '*migration*' --glob '*.sql'
rg -n 'getenv|process\.env|os\.environ|@Value\(' 
rg -n 'featureFlag|feature_flag|unleash|launchdarkly|toggle'
```
Also check: does `CREATE INDEX` use `CONCURRENTLY` (Postgres) or its equivalent?

---

## 7. Cost & efficiency

**Protects:** the bill, and the unit economics as usage grows.

**Probes**
- What's the cost per unit of work — per request, per million rows, per daily run — and what's the growth curve?
- For warehouse work (BigQuery, Snowflake, Databricks): how much data does the query scan, and is it partition- and cluster-pruned? A missing partition predicate is often a 100× cost difference with identical results, which is why it survives review.
- Does the job reprocess everything each run when it could process incrementally?
- What's the retention policy for anything new that's stored or logged? Log volume is a frequent surprise line item.
- Cross-region or cross-cloud egress?
- Is idle capacity provisioned for peak (always-on warehouse, oversized instance) when it could scale or suspend?

**Defects and signatures**
- `SELECT *` in a warehouse (columnar storage bills by columns scanned).
- Full refresh where incremental would do.
- No partition filter on a date-partitioned table; or a filter wrapped in a function that defeats pruning.
- Verbose debug logging left on in production.
- Per-row API calls to a paid service where a batch endpoint exists.
- Unbounded retention on intermediate/staging tables.
- Warehouse auto-suspend disabled or set very long.

---

## 8. Maintainability & testability

**Protects:** the cost of the *next* change.

**Probes**
- Is the failure path tested, or only the happy path? Untested error handling is usually broken error handling.
- Can this be tested without the network — is there a seam for the external dependency?
- What coupling does this introduce? A new synchronous dependency between services is an architectural commitment, not an implementation detail; it means the callee's availability now caps the caller's.
- Is there a contract test at the boundary, or does integration correctness rest on both sides being changed together by someone who remembers?
- Is the new logic in a place a future reader would look for it?

**Defects and signatures**
- Tests that assert only the happy path.
- Business logic embedded in a controller, handler, or migration script.
- Copy-pasted variant of an existing pipeline/handler with a small delta — the next change must now be made in two places, and won't be.
- Configuration expressed as code branches (`if (env == "prod")`) rather than config values.
- Mocking the thing under test rather than its dependency.

---

## 9. Compatibility & evolution

**Protects:** everyone who already depends on you.

**Probes**
- Is this change backward-compatible for existing clients? Adding a required field, narrowing a type, changing an enum's meaning, or tightening validation are all breaking, even when the schema technically still parses.
- Are there consumers you don't know about? Public API, shared database table, exported dataset, event topic — all have unknown readers by default.
- What's the versioning and deprecation path, and who is notified?
- For events/messages: are producer and consumer deployable independently, in either order?
- For a shared warehouse table: who queries it downstream, and does renaming a column break their dashboard?

**Defects and signatures**
- New required request field with no default.
- Enum value added where consumers `switch` exhaustively and throw on unknown.
- Semantic change without a rename — a field keeps its name but means something different, which no schema check catches.
- Removing a column from a published dataset without a deprecation window.
- Changing the meaning of a null.

---

## 10. Accessibility, i18n & UX-adjacent

**Protects:** users who don't match the developer's setup. Situational — only for user-facing surfaces.

**Probes**
- Keyboard operable, focus visible, focus managed on route/modal changes?
- Semantic elements and labels — is every interactive control reachable and named for a screen reader?
- Colour contrast, and is colour the *only* carrier of meaning anywhere?
- Loading, empty, and error states designed, or only the populated state?
- Text externalised for translation; layout tolerant of longer strings; dates, numbers, currency, and names formatted per locale rather than hardcoded to one.
- Time zones: are timestamps shown in the user's zone, and is the zone stated?

**Defects and signatures**
- `<div onClick>` instead of `<button>`.
- Images without alt text; icon-only buttons without accessible names.
- Concatenated translated strings (grammatically broken in most languages).
- Fixed-width containers around translated text.
- Client-side bundle growth — check what the change adds to the payload, since it's a performance issue that only shows up on slow devices and networks.
