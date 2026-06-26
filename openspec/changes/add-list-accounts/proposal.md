## Why

The scaffold from [add-account-scaffold](../add-account-scaffold/) ships a working Spring Boot service that serves `GET /api/v1/hello`, but it has no business endpoints and no persistence. This change introduces the first real endpoint — `GET /api/v1/accounts` — and drags in everything required to read account rows: Postgres, Flyway, the `account` table, JPA repository, persistence port, RFC 9457 Problem Details error handling (per [.claude/rules/controllers.md](../../../.claude/rules/controllers.md)), and the shared `GlobalExceptionHandler`. After this change, an operator can list accounts (initially empty); subsequent changes light up GET-by-id, open, lifecycle, money operations, etc.

## What Changes

- New REST endpoint `GET /api/v1/accounts` with Spring `Pageable` (default page size `50`, max `200`, default sort `openedAt DESC`) and optional filters `customerId`, `status`, `currency` (AND-combined).
- New Flyway migration creating the `account` table with the minimal column set this change needs: `id UUID PK`, `customer_id`, `currency CHAR(3)`, `display_name`, `status`, `balance_minor BIGINT`, `overdraft_limit_minor BIGINT`, `next_event_seq BIGINT NOT NULL DEFAULT 1`, `opened_at TIMESTAMPTZ`, `closed_at TIMESTAMPTZ NULL`, `version BIGINT`, `INDEX(customer_id)`. The columns the LIST endpoint doesn't use (balance, overdraft, next_event_seq, etc.) ship now to avoid migration churn in the next 4–5 changes.
- New `AccountPersistencePort` exposing `list(filters, pageable)`; JPA-backed adapter using Spring Data JPA + `AccountJpaEntity` + MapStruct mapping.
- New domain entity `Account` (`@Builder(toBuilder=true)`) and enum `AccountStatus { OPEN, FROZEN, CLOSED }`.
- RFC 9457 Problem Details error handling (`ProblemDetail` via `@ControllerAdvice`, per [.claude/rules/controllers.md](../../../.claude/rules/controllers.md)) + base `AccountServiceException` + `GlobalExceptionHandler` + initial exception types: `InvalidPageSizeException`, etc. as needed by this endpoint.
- New `libs.versions.toml` aliases: `spring-boot-starter-data-jpa`, `flyway-core`, `postgresql` (driver).
- Helm chart additions: Postgres datasource config in the ConfigMap (`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`); credentials wired via `--set` overrides or a referenced Secret (chart values include `database.passwordSecretName`).
- Local-dev `docker-compose.yml` under `services/account-service/local-dev/` adds Postgres.
- Testcontainers Postgres wired in test profile via `@Bean`.
- ArchUnit rules now also assert: model has no Spring/JPA/jakarta.validation imports.

## Capabilities

### New Capabilities

- `account-management`: established by this change with the List requirement. Subsequent changes add more requirements (Get, Open, Freeze, Unfreeze, Close, PATCH).

## Impact

- **Depends on** [add-account-scaffold](../add-account-scaffold/) (service skeleton, Helm chart).
- **New module structure** under `services/account-service/{model, port, persistence, exception, config, listaccounts}/`.
- **New Flyway migration** `V001__account.sql`.
- **Helm chart** gains Postgres datasource config + `database.passwordSecretName` value; the existing scaffold ConfigMap is extended.
- **Local-dev** gains Postgres in compose.
- **No mutations yet** → no idempotency, no outbox, no events. Those infra concerns arrive with [add-open-account](../add-open-account/).
- The endpoint returns an empty page until accounts can be created (by [add-open-account](../add-open-account/)); for testing in this slice, seed data via SQL/Testcontainers.
