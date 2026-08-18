# NFR review — [change name]

**Verdict:** [e.g. "No blockers. 2 majors to ticket before launch." / "1 blocker: the migration is not rollback-safe."]

## Profile

[1–2 sentences: what the change is, who depends on it, reversibility, what data it touches. Then note whether this review is based on the code or only on a description.]

## Scope

| Dimension | In scope | Why / why not |
|---|---|---|
| Performance & scalability | ✅ | Unbounded date range parameter |
| Reliability | ✅ | New synchronous third-party dependency |
| Data correctness | ➖ | Read-only, no state written |
| Security & privacy | ✅ | Returns customer records |
| Observability | ✅ | First external call in this service |
| Operability | ➖ | Feature-flagged, no schema change |
| Cost | ✅ | Per-request warehouse query |
| Maintainability | ➖ | Follows existing handler pattern |
| Compatibility | ➖ | New endpoint, no existing clients |
| Accessibility & i18n | ➖ | No UI surface |

## Findings

Ordered by severity. Each: evidence → trip wire → fix.

### 🔴 Blocker — [Dimension]: [one-line title]
**Evidence:** [file:line, config key, or the named missing artifact]
**Trip wire:** [the specific condition under which this becomes an incident]
**Fix:** [smallest concrete change]

### 🟠 Major — [Dimension]: [title]
**Evidence:**
**Trip wire:**
**Fix:**

### 🟡 Minor — [Dimension]: [title]
**Evidence:**
**Trip wire:**
**Fix:**

## Proposed budgets

Numbers invented here because none existed. Correct them.

| Quality | Proposed | Basis |
|---|---|---|
| p99 latency | 500ms at 50 rps | Interactive read default |
| Timeout (provider call) | 3s connect / 5s read | Must fit inside the 500ms… [or explain the mismatch] |
| Availability | — | Needs a product decision |

## Accepted risks

| Risk | Rationale | Revisit when |
|---|---|---|
| No circuit breaker on the provider call | Single low-traffic endpoint, failure is isolated | It's called from more than one path |

## Open questions

[Only questions whose answers would change a finding. If none, delete this section.]
