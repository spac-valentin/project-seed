# Repository Ports, Query Ports, and Mapping

Full rationale: `doc/architecture.md`, ADR `doc/adr/0004-split-lifecycle-repository-from-query-port.md`.

## Rules

- `domain.<Aggregate>Repository` (the lifecycle port) may only expose: `save`, `findById`/`load`, `nextIdentity`, and equivalent lifecycle operations. **Never** add a filtering/pagination/sorting/reporting method to this interface (e.g. `findByStatusAndCreatedAtBetween(...)`).
- Any read shaped by filters, pagination, sorting, or reporting belongs on a separate `application.port.out.<Aggregate>QueryPort`, implemented in `adapter.out.persistence.query`, returning a DTO/projection — never the domain aggregate type.
- Only build the full domain-model / JPA-entity split for aggregates that have real invariants to protect. For trivial reference/lookup data with no business rules, it's fine — and preferred — to skip the domain model and go controller → service → Spring Data repo → JPA entity directly. Don't apply the full structure unconditionally "for consistency."
- When a domain model and JPA entity both exist for an aggregate, write the mapper with **MapStruct**, not by hand. Do not hand-roll field-by-field mapping code.
- Don't introduce a 4th object representation (e.g. a separate "read model" class) unless the architecture doc's materialized-view evolution (ADR 0006) actually applies — composing two existing DTOs is usually enough.
