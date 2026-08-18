---
name: nfr-review
description: Surfaces and pressure-tests non-functional requirements (performance, reliability, data correctness, security, observability, operability, cost, maintainability) for a software change. Use this whenever designing, implementing, reviewing, or planning code — new endpoints, services, jobs, pipelines, schema changes, migrations, integrations, infrastructure — even when the user only asks for the functional implementation and never says the words "non-functional requirements", "NFR", "production-ready", or "at scale". Also use for design docs, RFCs, architecture proposals, PR review, and pre-launch readiness checks.
---

# Non-Functional Requirement Review

Functional requirements say what the system does. Non-functional requirements (NFRs) say what it must remain true *under conditions the happy path never sees*: load, failure, growth, attack, time, and a person on call at 3am. Code passes review on the functional axis and then falls over on the non-functional one, because nobody wrote down what "fast enough" or "reliable enough" meant.

This skill turns that into a bounded, evidence-based pass over a specific change.

## The three failure modes to avoid

Most NFR advice is worthless for one of these reasons. Guard against all three.

1. **Generic recitation.** "Consider adding caching and monitoring" applies to every change ever written and therefore helps with none of them. Every finding must name a specific file, function, query, or config — or a specific artifact that should exist and doesn't.
2. **Gold-plating.** An internal admin endpoint used four times a day does not need a circuit breaker. Scope to what the change's actual blast radius justifies (see Step 1).
3. **Nagging.** If the user has already considered a risk and accepted it, record it as an accepted risk and stop raising it. Repeating a rejected finding trains people to skim the whole review.

## Workflow

### Step 1 — Profile the change before saying anything about it

Do not open the checklist yet. First establish the blast radius, because that determines which dimensions are even in scope:

- **What kind of change is this?** New endpoint, batch/stream job, schema or migration, third-party integration, refactor, infra/config, UI. Read `.github/skills/nfr-review/references/archetypes.md` — it maps each archetype to the dimensions that actually bite, plus starting budgets.
- **Who or what depends on it?** Internal-only, one team, all customers, another service synchronously, a downstream warehouse.
- **What's the reversibility?** Feature-flagged and instant-rollback, versus a destructive migration or a public API contract.
- **What data does it touch?** None, internal metadata, customer PII, money, credentials.

State this profile in one or two sentences at the top of the review, then select **3–6 dimensions**. Reviewing all ten dimensions on every change is the same as reviewing none. If a dimension is out of scope, say so explicitly in one line — that's information too, and it stops the reader wondering whether it was missed or dismissed.

### Step 2 — Gather evidence from the actual code

Findings asserted from pattern-matching on the description are guesses. Look. `.github/skills/nfr-review/references/dimensions.md` has per-dimension probes and stack-specific search patterns (Java/Spring, Python, Node, SQL/warehouse, Kubernetes) for exactly this.

Concretely: read the changed files and their call sites, check the config for the timeouts and pool sizes the code assumes, look for the test that covers the failure case, and grep for the thing that should be there. Absence is evidence — a retry loop with no idempotency key, an outbound HTTP client with no configured timeout, a new table with no index supporting the query that reads it.

If code isn't available (design doc, planning conversation), switch to interrogation mode: ask the smallest number of questions that would change the answer, and say plainly that the review is based on the description rather than the code.

### Step 3 — Convert vague qualities into numbers

"It should be fast" is not reviewable. "p99 under 200ms at 50 rps, degrading to shed load rather than queue" is. For each in-scope dimension, either find the existing budget or propose one and flag it as a proposal:

| Instead of | Write |
|---|---|
| "Should be fast" | p50/p99 latency target at a stated request rate |
| "Should be reliable" | Availability target, plus RPO/RTO if it holds state |
| "Should handle load" | Peak concurrent volume, and behaviour past that point |
| "Should be secure" | Who may call it, what happens to unauthenticated callers, where secrets live |
| "Should be observable" | The specific alert that fires, and on which signal |
| "Should be cheap" | Cost per unit of work, and what growth curve it follows |

A proposed number the team corrects to a better one is a success. Silence is not.

### Step 4 — Write findings with a trip wire

Each finding follows this shape. The trip wire is the part people skip and the part that makes the finding actionable — it converts "this is bad practice" into "here is when this bites you," which is what lets someone rationally defer it.

- **Dimension + one-line title**
- **Evidence** — file/line, config key, or the named missing artifact
- **Trip wire** — the specific condition under which this becomes an incident (e.g. "first time the payment provider takes >30s to respond", "at ~3× current row count", "on the first retry after a partial write")
- **Severity** — see below
- **Fix** — the smallest concrete change that removes the risk, with the effort implied

Severity is defined by the trip wire, not by taste:

- **Blocker** — the trip wire is reachable in normal operation, or the change is irreversible and wrong. Fix before merge.
- **Major** — reachable under realistic load, failure, or growth within the planning horizon. Needs a ticket now.
- **Minor** — real but bounded, or cheap to fix later. Note it.
- **Accepted risk** — the user or team knowingly took it. Record the rationale so the next reader doesn't relitigate it.

### Step 5 — Deliver the review

Use `.github/skills/nfr-review/assets/report-template.md`. Keep it short: the profile, a scope table, the findings ordered by severity, and accepted risks. Findings before prose. If there are zero Blockers and Majors, say that in the first line rather than burying it — a clean review is a useful result and should read like one.

When operating *during* implementation rather than after it, don't produce a report at all. Fold the NFR work into the code as you write it — the timeout, the index, the structured log, the idempotency key — and note the choices briefly at the end, flagging only the ones that need a human decision (a budget you invented, a tradeoff you picked, a risk you're deliberately leaving open).

## Dimensions

Full catalog with probes, common defects, and search patterns: `.github/skills/nfr-review/references/dimensions.md`. Read the sections for the dimensions selected in Step 1 rather than the whole file.

1. **Performance & scalability** — latency budgets, throughput, N+1s, pagination, pool sizing, backpressure
2. **Reliability & fault tolerance** — timeouts, retries, idempotency, partial failure, degradation, poison messages
3. **Data correctness & consistency** — transaction boundaries, delivery semantics, ordering, late/duplicate data, schema evolution, backfill
4. **Security & privacy** — authn/authz, secrets, injection, PII handling, encryption, audit trail
5. **Observability** — structured logs, RED/USE metrics, tracing, correlation IDs, alerting on symptoms
6. **Operability & deployability** — config, migration/rollback, zero-downtime, feature flags, runbook
7. **Cost & efficiency** — compute/query/storage cost per unit, retention, egress, growth curve
8. **Maintainability & testability** — seams, contract tests, failure-path tests, coupling introduced
9. **Compatibility & evolution** — API/schema/wire compatibility, versioning, client migration
10. **Accessibility, i18n & UX-adjacent** — situational; applies to user-facing surfaces

## Worked example

**Change:** new `POST /v1/exports` endpoint that kicks off a report generation against the warehouse and emails a link.

**Profile:** customer-facing synchronous endpoint, fans out to a long-running warehouse query and an email provider, reversible (new endpoint, feature-flagged). In scope: reliability, performance, cost, observability, security. Out of scope: i18n (no user-visible copy beyond the existing template), accessibility (no UI).

**Finding (Blocker) — Reliability: synchronous request holds a connection for the query duration**
Evidence: `ExportController.create()` calls `warehouseClient.runExport()` inline; no async handoff.
Trip wire: first export over the 30s ALB idle timeout — the client sees a 504 while the query keeps running and the email still sends, so the user gets a link for a request they were told failed.
Fix: return `202` with a job id, run the export on a worker, poll or webhook for completion.

**Finding (Major) — Cost: unbounded query scan per request**
Evidence: no date-range constraint validated in `ExportRequest`; the generated SQL has no partition predicate.
Trip wire: one customer requesting all-time export scans the full partition set; at current table size that's roughly a full-table scan per click, and the endpoint is unthrottled.
Fix: require an explicit bounded range, cap the span, and add a per-account concurrent export limit.

Note the shape: each one names the artifact, states when it detonates, and proposes something specific. That's the bar.

## Reference files

- `.github/skills/nfr-review/references/archetypes.md` — change archetype → which dimensions matter, with starting budgets. Read in Step 1.
- `.github/skills/nfr-review/references/dimensions.md` — the full catalog. Read the relevant sections in Step 2.
- `.github/skills/nfr-review/assets/report-template.md` — output structure for a standalone review.
