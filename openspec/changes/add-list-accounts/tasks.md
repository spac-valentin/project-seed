## 1. Persistence foundation

- [ ] 1.1 Add `libs.versions.toml` aliases: `spring-boot-starter-data-jpa`, `flyway-core`, `postgresql`
- [ ] 1.2 Wire into `services/account-service/build.gradle` via `libs.<alias>`
- [ ] 1.3 Configure `lock_timeout=5s`, `statement_timeout=10s` in `application.yml`
- [ ] 1.4 Flyway `V001__account.sql`: full column set per design D1 — `id UUID PK`, `customer_id`, `currency CHAR(3)`, `display_name`, `status`, `balance_minor BIGINT`, `overdraft_limit_minor BIGINT`, `next_event_seq BIGINT NOT NULL DEFAULT 1`, `opened_at TIMESTAMPTZ`, `closed_at TIMESTAMPTZ NULL`, `version BIGINT`, `INDEX(customer_id)`
- [ ] 1.5 Local-dev `docker-compose.yml` adds Postgres under `services/account-service/local-dev/`
- [ ] 1.6 Testcontainers Postgres wired in test profile via `@Bean`

## 2. Domain + persistence layer

- [ ] 2.1 Add domain entity `Account` (`@Builder(toBuilder=true)`) and enum `AccountStatus { OPEN, FROZEN, CLOSED }`
- [ ] 2.2 Add typed id wrapper `AccountId` (record)
- [ ] 2.3 Define `AccountPersistencePort.list(filters, pageable)`
- [ ] 2.4 `AccountJpaEntity` + Spring Data JPA repository implementing the port
- [ ] 2.5 MapStruct mapper between `AccountJpaEntity` and domain `Account`

## 3. Error handling (RFC 9457 Problem Details)

- [ ] 3.1 Add base `AccountServiceException` and concrete `InvalidPageSizeException` / `InvalidFilterValueException` as needed
- [ ] 3.2 `GlobalExceptionHandler` (`@ControllerAdvice`) mapping every exception to an RFC 9457 `ProblemDetail` (`Content-Type: application/problem+json`, per [.claude/rules/controllers.md](../../../.claude/rules/controllers.md)) with the spec's HTTP status
- [ ] 3.3 Unit tests for the mapping table

## 4. List endpoint

- [ ] 4.1 `listaccounts/` feature package: `ListAccountsService`, `ListAccountsController` (`GET /api/v1/accounts`)
- [ ] 4.2 `Pageable` parameters (`page`, `size`, `sort`); default sort `openedAt DESC`; default page size `50`; max page size `200` (values above clamped)
- [ ] 4.3 Optional filters `customerId`, `status`, `currency` (AND-combined); invalid values → 400
- [ ] 4.4 `AccountResponse` DTO; MapStruct mapper from `Account`
- [ ] 4.5 OpenAPI `@Operation` annotations with example response
- [ ] 4.6 Unit tests for the service with mocked port
- [ ] 4.7 Integration tests with Testcontainers + seeded data: filter by `customerId`; page size clamp at 200; default page size 50; empty page when no data; invalid status value → 400

## 5. Architecture tests

- [ ] 5.1 ArchUnit verifies: domain `Account` has no Spring/JPA/jakarta.validation imports; ports end with `Port`; no `@Autowired` on fields; no `@Component`/`@Service`; no `System.out`

## 6. Helm chart additions

- [ ] 6.1 Extend `values.yaml` with `database.{host, port, name, username, passwordSecretName}`
- [ ] 6.2 Extend the existing ConfigMap template to include `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` derived from values
- [ ] 6.3 Extend the Deployment template to inject `SPRING_DATASOURCE_PASSWORD` from the referenced Secret via `valueFrom.secretKeyRef`
- [ ] 6.4 `helm template` with defaults renders a valid Deployment + ConfigMap pointing at the local-dev Postgres; `helm lint` clean

## 7. Documentation

- [ ] 7.1 Extend `services/account-service/README.md`: how to run Postgres locally (compose up), how to apply Flyway migrations (Spring Boot does it on startup), how to seed test data, link to spec
- [ ] 7.2 Document filter and pagination contract in the OpenAPI

## 8. Build & verify

- [ ] 8.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 8.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 8.3 `./gradlew :services:account-service:test`
- [ ] 8.4 `scripts/lint.sh` clean
- [ ] 8.5 `./gradlew :services:account-service:jibDockerBuild` produces a local image
- [ ] 8.6 `helm lint services/account-service/deploy/helm/account-service`
- [ ] 8.7 Manual end-to-end: install via Helm, `curl /api/v1/accounts` returns `200 {"content":[],...}` (empty page)

## 9. OpenSpec finalization

- [ ] 9.1 `openspec status --change "add-list-accounts"` reports all artifacts done
- [ ] 9.2 After implementation and merge, run `/opsx:archive add-list-accounts`
