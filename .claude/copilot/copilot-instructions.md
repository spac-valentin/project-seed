<!-- Add this block to your existing .github/copilot-instructions.md.
     It makes Copilot apply NFR thinking ambiently on risky changes,
     and delegate a full pass to the NFR Review custom agent when warranted. -->

## Non-functional requirements

When a change adds a network call, a database migration, a scheduled or async job, a new query pattern, or touches PII or money, do not stop at the functional implementation. Before proposing the change, check the non-functional axis for that specific change: pick the 3–6 dimensions that actually apply (performance, reliability, data correctness, security, observability, operability, cost, compatibility) rather than reciting all of them, and fold in the concrete safeguards the change needs — a timeout on every outbound call, an index for every new query predicate, an idempotency key on every retry path, a bounded range on every unbounded input, a structured log and an alert on every new dependency.

Convert vague qualities into numbers the change can be held to: a latency budget, a timeout shorter than the caller's own, a freshness SLA for a pipeline, a cost-per-unit-of-work for anything that scans data. State any budget you invent as a proposal to be corrected.

For a substantial change, a migration, or anything customer-facing, delegate a full review to the **NFR Review** custom agent (`@NFR Review`) rather than doing it inline, so the review runs with its own context and the full dimension catalog.
