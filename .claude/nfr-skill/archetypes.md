# Change archetypes → dimension routing

Use this in Step 1 to pick which dimensions to review. The point is to *exclude* dimensions, not to include all of them. Columns are ordered by how often they cause the incident for that archetype.

Abbreviations: **Perf** performance/scalability · **Rel** reliability · **Data** data correctness · **Sec** security/privacy · **Obs** observability · **Ops** operability · **Cost** · **Maint** maintainability · **Compat** compatibility/evolution · **UX** accessibility/i18n.

| Archetype | Almost always in scope | Usually out of scope |
|---|---|---|
| New synchronous API endpoint (external) | Sec, Rel, Perf, Obs, Compat | UX, Cost (unless it fans out to paid infra) |
| New synchronous endpoint (internal-only) | Rel, Perf, Obs | Sec (still check authz), UX, Cost |
| Call to a new third-party service | Rel, Obs, Sec, Cost | Data, UX |
| Async worker / queue consumer | Rel, Data, Obs, Ops | UX, Compat |
| Scheduled batch job | Data, Rel, Cost, Obs | Sec, UX |
| Streaming / CDC pipeline | Data, Rel, Cost, Obs, Ops | UX, Sec (unless PII in stream) |
| Database schema change / migration | Data, Ops, Compat, Perf | UX, Cost |
| New table / query pattern | Perf, Cost, Data | Sec, UX |
| Warehouse model (dbt/SQL transform) | Data, Cost, Maint | Sec (unless PII), Rel, UX |
| Caching layer added | Data, Perf, Obs, Ops | Sec, UX |
| Authn/authz change | Sec, Rel, Obs, Compat | Cost, UX |
| Config / infra / deployment change | Ops, Rel, Obs | Data, UX, Maint |
| Refactor with no behaviour change | Maint, Compat, Perf (regression) | Sec, Cost, UX |
| User-facing UI feature | UX, Perf (client), Sec, Obs | Data, Cost |
| Internal CLI / dev tooling | Maint, Ops | Sec, Perf, Cost, UX |
| Anything touching money or billing | Data, Sec, Rel, Obs, Ops | UX |
| Anything touching PII | Sec, Data, Ops, Compat | Cost |

## Escalation modifiers

These override the table. Any one of them promotes the named dimension into scope regardless of archetype.

- **Irreversible** (destructive migration, published API, sent email, external side effect) → Ops and Data become mandatory, and severity thresholds tighten one level.
- **Synchronous dependency on something you don't control** → Rel mandatory (timeout, fallback, blast radius of the dependency being down).
- **Unbounded input** (user-supplied limit, date range, batch size, file upload, list parameter) → Perf and Cost mandatory.
- **Fan-out** (one request causes N downstream calls or rows) → Perf, Cost, Rel mandatory.
- **New retry or replay path** → Data mandatory (idempotency, exactly-once claims).
- **New persistent state** → Ops mandatory (backup, RPO/RTO, retention).
- **First of its kind in the codebase** (first queue, first cron, first external call) → Ops and Obs mandatory; there's no existing pattern to inherit safety from.

## Starting budgets

Use these as defaults when no budget exists. They are conversation-starters to be corrected, not standards. Always state them as proposals.

**Latency (server-side, excluding client network)**
- Interactive user-facing read: p50 < 100ms, p99 < 500ms
- Interactive write: p50 < 300ms, p99 < 1s
- Service-to-service internal call: p99 < 200ms
- Anything over ~2s expected: should be async with a job id, not a held connection

**Timeouts** — every outbound call needs one, and it must be shorter than the caller's own budget. A common defect is a chain where each layer's timeout is longer than its caller's, so the outer layer gives up first and the work continues orphaned.
- Connect timeout: 1–3s
- Read timeout: set to the caller's remaining budget, not a round number picked by habit

**Retries** — bounded (typically ≤3), exponential backoff with jitter, only on retryable errors (timeouts, 5xx, connection resets — never 4xx), and only where the operation is idempotent or carries an idempotency key.

**Availability / recovery**
- Internal tooling: no formal target; document the degraded path
- Customer-facing: state the target explicitly (99.9% ≈ 43min/month of budget)
- Stateful: RPO (how much data may be lost) and RTO (how long to restore) written down, and a restore actually tested

**Data freshness (pipelines)** — state the SLA explicitly: "rows land in the warehouse within N minutes of the source commit", plus what happens on late-arriving and duplicate records.

**Cost** — express as cost per unit of work (per request, per million rows, per daily run) and identify the growth curve. Linear in traffic is fine; quadratic in rows, or linear in *stored* data on every run, is the thing to catch early.

**Alerting** — alert on symptoms the user feels (error rate, latency, freshness lag, queue depth growing unboundedly), not on causes (CPU). Every alert needs a documented action; if the answer to "what do I do when this fires" is "look at it", it's a dashboard, not an alert.
