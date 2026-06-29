# Cross-Service and Cross-Table Reads

Full rationale: `doc/architecture.md`, ADR `doc/adr/0006-cross-service-read-composition.md`.

## Rules

- A query joining tables that belong to the **same** service (same database) is a normal SQL/JPQL join inside that service's own query adapter. No restriction here.
- A query needing data owned by a **different** microservice must go through that service's own query port/API and be composed in the calling service's adapter. **Never** write code that queries another service's database/schema directly, even if it's technically reachable in a shared local/dev environment — there is no shared-schema escape hatch.
- Do not build a materialized read-model/projection table speculatively. That's an explicitly deferred evolution (ADR 0006), to be built only once live cross-service fan-out is measured to be a real performance or coupling problem — flag it as an option if you see the pattern, don't build it preemptively.
- Resilience handling (timeouts, circuit breakers, retries, fallback) for the live cross-service call is out of scope for these rules — check for separate resilience documentation/configuration before assuming a cross-service call is safe to leave unprotected, but don't invent a resilience strategy here either; raise it instead.
