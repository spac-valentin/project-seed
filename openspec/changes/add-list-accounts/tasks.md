## 0. Skeleton

- [ ] 0.1 Add `libs.versions.toml` aliases: `spring-boot-starter-data-jpa`, `flyway-core`, `postgresql`
- [ ] 0.2 Wire into `services/account-service/build.gradle` via `libs.<alias>`
- [ ] 0.3 Stub `AccountPersistencePort.list(filters, pageable)` interface
- [ ] 0.4 `listaccounts/` feature package: stub `ListAccountsService`, stub `ListAccountsController` (`GET /api/v1/accounts`), `AccountResponse` record
- [ ] 0.5 Stub `GlobalExceptionHandler` (`@ControllerAdvice`) — empty, wired

## A. Domain model

- [ ] A.1 Add domain entity `Account` (`@Builder(toBuilder=true)`) and enum `AccountStatus { OPEN, FROZEN, CLOSED }`
- [ ] A.2 Add typed id wrapper `AccountId` (record)
- [ ] A.3 Add base `AccountServiceException` and concrete `InvalidPageSizeException` / `InvalidFilterValueException`
- [ ] A.4 ArchUnit verifies: domain `Account` has no Spring/JPA/jakarta.validation imports; ports end with `Port`; no `@Autowired` on fields; no `@Component`/`@Service`; no `System.out`

## B. Persistence & messaging

- [ ] B.1 Configure `lock_timeout=5s`, `statement_timeout=10s` in `application.yml`
- [ ] B.2 Flyway `V001__account.sql`: full column set per design D1 — `id UUID PK`, `customer_id`, `currency CHAR(3)`, `display_name`, `status`, `balance_minor BIGINT`, `overdraft_limit_minor BIGINT`, `next_event_seq BIGINT NOT NULL DEFAULT 1`, `opened_at TIMESTAMPTZ`, `closed_at TIMESTAMPTZ NULL`, `version BIGINT`, `INDEX(customer_id)`
- [ ] B.3 Local-dev `docker-compose.yml` adds Postgres under `services/account-service/local-dev/`
- [ ] B.4 Testcontainers Postgres wired in test profile via `@Bean`
- [ ] B.5 `AccountJpaEntity` + Spring Data JPA repository implementing the port
- [ ] B.6 MapStruct mapper between `AccountJpaEntity` and domain `Account`

## C. Services

- [ ] C.1 Implement `ListAccountsService`: `Pageable` parameters (`page`, `size`, `sort`); default sort `openedAt DESC`; default page size `50`; max page size `200` (values above clamped)
- [ ] C.2 Optional filters `customerId`, `status`, `currency` (AND-combined); invalid values → 400
- [ ] C.3 `GlobalExceptionHandler` mapping every exception to an RFC 9457 `ProblemDetail` (`Content-Type: application/problem+json`)
- [ ] C.4 Unit tests for the service with mocked port
- [ ] C.5 Unit tests for the exception mapping table

## D. Controllers & DTOs

- [ ] D.1 Finalize `ListAccountsController` wiring, `AccountResponse` DTO, MapStruct mapper from `Account`
- [ ] D.2 OpenAPI `@Operation` annotations with example response
- [ ] D.3 Integration tests with Testcontainers + seeded data: filter by `customerId`; page size clamp at 200; default page size 50; empty page when no data; invalid status value → 400

## E. Cross-cutting

- [ ] E.1 Helm chart: extend `values.yaml` with `database.{host, port, name, username, passwordSecretName}`
- [ ] E.2 Extend the existing ConfigMap template to include `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` derived from values
- [ ] E.3 Extend the Deployment template to inject `SPRING_DATASOURCE_PASSWORD` from the referenced Secret via `valueFrom.secretKeyRef`
- [ ] E.4 `helm template` with defaults renders a valid Deployment + ConfigMap pointing at the local-dev Postgres; `helm lint` clean
- [ ] E.5 Extend `services/account-service/README.md`: how to run Postgres locally (compose up), how to apply Flyway migrations, how to seed test data, link to spec
- [ ] E.6 Document filter and pagination contract in the OpenAPI

## Build & verify

- [ ] V.1 `./gradlew :services:account-service:spotlessApply`
- [ ] V.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] V.3 `./gradlew :services:account-service:test`
- [ ] V.4 `scripts/lint.sh` clean
- [ ] V.5 `./gradlew :services:account-service:jibDockerBuild` produces a local image
- [ ] V.6 `helm lint services/account-service/deploy/helm/account-service`
- [ ] V.7 Manual end-to-end: install via Helm, `curl /api/v1/accounts` returns `200 {"content":[],...}` (empty page)

## OpenSpec finalization

- [ ] F.1 `openspec status --change "add-list-accounts"` reports all artifacts done
- [ ] F.2 After implementation and merge, run `/opsx:archive add-list-accounts`
