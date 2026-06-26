## Context

This is the first feature change after the scaffold. It introduces persistence (Postgres + Flyway + JPA) and the `account-management` capability with a single requirement: list accounts. Subsequent changes add the rest of `account-management` (get, open, lifecycle, PATCH) and other capabilities (idempotency, outbox, ledger, etc.) as their first user-facing endpoint demands them.

## Goals / Non-Goals

**Goals**
- Establish Postgres + Flyway + JPA + persistence-port pattern for every later change.
- A first endpoint that proves the persistence wiring end-to-end.
- `Pageable` list with sensible defaults and filters.

**Non-Goals**
- Mutations of any kind (idempotency, outbox, events all arrive with [add-open-account](../add-open-account/)).
- Money operations (ledger arrives with [add-credit-account](../add-credit-account/)).
- Authentication (gateway trust model, established once `X-Principal` is needed by mutations in [add-open-account](../add-open-account/)).

## Decisions

### D1. Account table — full column set up front

The `account` table ships with all columns later changes will need: `balance_minor`, `overdraft_limit_minor`, `next_event_seq`, `closed_at`, `version`. Only the LIST-relevant subset is read by this change, but adding the columns now avoids a migration churn parade in the next 4–5 changes.

No `CHECK` constraint on `balance_minor` — by the time [add-credit-account](../add-credit-account/) lands, REVERSAL and INTEREST rows may legitimately push the cached balance past the overdraft limit; the constraint lives on `ledger_entry` with a carve-out, not here.

**Alternatives considered.** (a) Add columns lazily — rejected: 4 migrations for the same table in 4 changes is noisy and forces ordering coupling. (b) Use generated columns or DEFAULTs to retrofit — rejected: simpler to declare upfront.

### D2. List pagination — `Pageable`, default 50, max 200

Per [.claude/rules/controllers.md](../../../.claude/rules/controllers.md). Default sort `openedAt DESC`. Values above 200 clamped server-side. Cursor pagination is reserved for ledger endpoints (justified by an ADR in [add-list-entries](../add-list-entries/)).

### D3. Filters — `customerId`, `status`, `currency`, AND-combined

JPA `Specification` or QueryDSL — implementer's choice. Filters compose with AND. Unknown filter values (e.g. `status=BANANA`) return `400 Bad Request` via `GlobalExceptionHandler`.

### D4. Persistence layer — Spring Data JPA + MapStruct

JPA-backed `AccountPersistencePort` adapter, MapStruct between `AccountJpaEntity` and the domain `Account` record. Per [.claude/rules/domain-model.md](../../../.claude/rules/domain-model.md), the domain is framework-free; JPA annotations live only on `AccountJpaEntity`.

### D5. Database connectivity — values + Secret

Helm values expose `database.host`, `database.port`, `database.name`, `database.username`, and a `database.passwordSecretName` pointing at a K8s Secret. Local-dev defaults wire to the Postgres in `docker-compose.yml`. CI / prod override via `--set` or a values override file.

### D6. Domain entity — `Account` as `@Builder(toBuilder=true)` Lombok

Per the project's Lombok conventions ([feedback memory: Lombok conventions](../../../../.claude/projects/-Users-vspac-Projects-project-seed/memory/feedback_lombok_conventions.md)). Mutators return a new instance via `toBuilder()`.

## Risks / Trade-offs

- **Empty list initially** — until [add-open-account](../add-open-account/) lands, there's no way to create accounts via the API. *Mitigation*: integration tests use Testcontainers Postgres with seeded data; the endpoint returns a well-formed empty page in production until the create endpoint exists.
- **Adding all columns upfront** is mild over-design for this slice alone, but saves ~4 migrations of the same table over the next changes.

## Migration Plan

Greenfield. `V001__account.sql` creates the table.

## Open Questions

- **Helm chart Postgres credentials**: chart uses a referenced Secret (`database.passwordSecretName`) by default. For local-dev, the chart's values can hard-code a Secret-less password or reference a dev Secret. Confirm the local-dev path is documented in the README extension.
