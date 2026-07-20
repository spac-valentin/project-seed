## 0. Skeleton

- [ ] 0.1 Register `transfer-service`, `notification-service`, `payment-gateway-service` in `settings.gradle` and create their `build.gradle` files (mirror `account-service` structure)
- [ ] 0.2 Create `<Service>Application.java` entry points and `application.yml` stubs for all three new services
- [ ] 0.3 Create ArchUnit `ConventionArchTest` for each new service (copy template from `config/archunit/`)
- [ ] 0.4 Extend `account-service` package layout: add `model/`, `port/`, `persistence/`, `exception/`, `config/` stubs alongside existing `hello/`
- [ ] 0.5 Define outbound port interfaces in each service's `port/` package: `AccountRepository`, `TransactionLogPort` (account-service); `TransferRepository`, `OutboxPort` (transfer-service); `NotificationRepository`, `PreferenceRepository`, `AuditLog`, `MessageSender` (notification-service); `InstructionRepository`, `OutboxPort` (payment-gateway-service)
- [ ] 0.6 Add Gradle dependencies to each service `build.gradle`: Spring Data JPA, PostgreSQL driver, Flyway, MapStruct, Spring Validation — add only on first use per service

## A. Domain model

- [ ] A.1 `account-service` domain: `Account` (id `AccountId`, ownerName, balanceMinor `Money`, currency, status `AccountStatus`), `Money` value type, `AccountId` typed UUID wrapper, `AccountStatus` enum (`ACTIVE`, `CLOSED`), `TransactionRecord` (idempotency key, amount, type)
- [ ] A.2 `account-service` domain unit tests: `Account.debit()` reduces balance, throws `InsufficientFundsException` when balance is short; `Account.credit()` increases balance; `Account.close()` sets status; closed account rejects debit/credit
- [ ] A.3 `transfer-service` domain: `Transfer` (id `TransferId`, type `TransferType`, state `TransferState` enum, sourceAccountId, targetAccountId, amountMinor `Money`, idempotencyKey, createdAt); `TransferState` enum (`INITIATED`, `DEBITED`, `SUBMITTED`, `COMPLETED`, `FAILED`, `COMPENSATION_PENDING`, `COMPENSATED`, `REQUIRES_MANUAL_REVIEW`); `OutboxEvent` value object
- [ ] A.4 `transfer-service` domain unit tests: `Transfer` state machine transitions — valid transitions succeed, invalid transitions throw; idempotency key equality; `OutboxEvent` construction
- [ ] A.5 `notification-service` domain: `NotificationPreference` (userId `UserId`, channels `Set<Channel>`, quietHoursStart, quietHoursEnd, zoneId, language), `Notification` (id, userId, eventId, type, channel, status `NotificationStatus`, attemptCount, scheduledAt), `DeliveryAttempt` (notificationId, attemptedAt, channel, outcome, errorMessage), `AuditEntry` (userId, eventId, eventType, notifiedAt, channels)
- [ ] A.6 `notification-service` domain unit tests: quiet-hours check (`isInQuietWindow(now, zoneId)`); channel routing returns one notification per preferred channel; `Notification.markSent()` / `markFailed()` transitions; max-attempts guard prevents over-retry
- [ ] A.7 `payment-gateway-service` domain: `PaymentInstruction` (transferId `TransferId`, targetBic, targetIban, amountMinor `Money`, currency, idempotencyKey, status `InstructionStatus`, settledAt, failureReason); `InstructionStatus` enum (`PENDING`, `SETTLED`, `FAILED`)
- [ ] A.8 `payment-gateway-service` domain unit tests: `PaymentInstruction.settle()` / `fail()` transitions; idempotency key equality

## B. Persistence & messaging

- [ ] B.1 `account-service` Flyway migrations: `V1__create_accounts.sql` (accounts table), `V2__create_transaction_log.sql` (transaction_log table with idempotency_key unique constraint)
- [ ] B.2 `account-service` JPA entities and Spring Data repositories: `AccountEntity`, `TransactionLogEntity`, `AccountJpaRepository`, `TransactionLogJpaRepository`; implement `AccountRepository` port and `TransactionLogPort` port
- [ ] B.3 `account-service` persistence integration tests: `@DataJpaTest` — save/load `Account`, debit/credit via repository, duplicate idempotency key rejected by unique constraint
- [ ] B.4 `transfer-service` Flyway migrations: `V1__create_transfers.sql`, `V2__create_outbox_events.sql` (outbox_events with `published` boolean, `event_type`, `payload` JSONB)
- [ ] B.5 `transfer-service` JPA entities and repositories: `TransferEntity`, `OutboxEventEntity`, `TransferJpaRepository`, `OutboxEventJpaRepository`; implement `TransferRepository` port and `OutboxPort`
- [ ] B.6 `transfer-service` persistence integration tests: `@DataJpaTest` — save/load `Transfer`, outbox event insert + mark published, idempotency key unique constraint
- [ ] B.7 `transfer-service` Spring Integration outbox poller: `IntegrationFlow` that polls `outbox_events WHERE published = false`, publishes to Pub/Sub topic `transfer-events`, marks `published = true`
- [ ] B.8 `transfer-service` Pub/Sub subscriber for `payment-events`: `@PubSubSubscriber` / `MessageReceiver` bean that routes to `HandlePaymentEvent` inbound port
- [ ] B.9 `transfer-service` messaging integration tests: `@SpringIntegrationTest` with embedded Pub/Sub emulator — publish to outbox, verify message appears on topic; receive `PaymentSettled` event, verify state transition
- [ ] B.10 `notification-service` Flyway migrations: `V1__create_preferences.sql`, `V2__create_notifications.sql`, `V3__create_delivery_attempts.sql`, `V4__create_audit_entries.sql` (audit_entries: no UPDATE/DELETE grants in migration)
- [ ] B.11 `notification-service` JPA entities and repositories: `PreferenceEntity`, `NotificationEntity`, `DeliveryAttemptEntity`, `AuditEntryEntity`; implement all four repository ports; `AuditLog` port must use `INSERT`-only adapter (no save-on-existing)
- [ ] B.12 `notification-service` persistence integration tests: preference upsert; notification status transitions; delivery attempt append; audit entry cannot be updated (assert no dirty-check UPDATE)
- [ ] B.13 `notification-service` Pub/Sub subscriber for `transfer-events`: `MessageReceiver` bean with idempotent consumer guard (check `processed_events` table or `AuditEntry` by eventId)
- [ ] B.14 `payment-gateway-service` Flyway migrations: `V1__create_instructions.sql` (idempotency_key unique constraint), `V2__create_outbox_events.sql`
- [ ] B.15 `payment-gateway-service` JPA entities and repositories: `InstructionEntity`, `OutboxEventEntity`; implement `InstructionRepository` and `OutboxPort`
- [ ] B.16 `payment-gateway-service` persistence integration tests: instruction save + idempotency duplicate rejection; outbox write + publish cycle
- [ ] B.17 `payment-gateway-service` Spring Integration outbox poller (mirrors transfer-service pattern): poll → publish to `payment-events` → mark published
- [ ] B.18 `payment-gateway-service` rail simulator: `@Scheduled` or async task that transitions `PENDING` instructions to `SETTLED` after configurable delay (local profile); `FailingRailStub` bean for `test` profile

## C. Services

- [ ] C.1 `account-service` `AccountService`: implement `openAccount`, `closeAccount`, `findById`, `findAll`, `debit` (with idempotency check + `SELECT FOR UPDATE` via `@Lock(PESSIMISTIC_WRITE)` on repository), `credit` (same pattern), `executeTransfer` (debit + credit in single `@Transactional`), `executeDebit`, `executeCredit`
- [ ] C.2 `account-service` service unit tests: mock `AccountRepository` and `TransactionLogPort`; test all service methods including idempotency no-op path, insufficient-funds exception, closed-account rejection
- [ ] C.3 `transfer-service` `TransferService` (internal): implement `initiateInternalTransfer` — call account-service `executeTransfer` via `AccountServicePort` (HTTP client), persist transfer, write outbox event — all in `@Transactional`
- [ ] C.4 `transfer-service` `TransferService` (external saga): implement `initiateExternalTransfer`; `onDebitComplete`; `onSubmitComplete`; `onPaymentSettled`; `onPaymentFailed` (triggers compensation); `onCompensationFailed` → `REQUIRES_MANUAL_REVIEW` + ERROR log
- [ ] C.5 `transfer-service` Resilience4j configuration bean: `Bulkhead`, `CircuitBreaker`, `Retry`, `TimeLimiter` instances wired in `ResilienceConfig`; `AccountServiceAdapter` and `PaymentGatewayAdapter` apply the decorator stack
- [ ] C.6 `transfer-service` service unit tests: mock `AccountServicePort`, `PaymentGatewayPort`, `TransferRepository`, `OutboxPort`; test all saga transitions; test Resilience4j fallback methods fire on simulated exceptions
- [ ] C.7 `notification-service` `NotificationService`: implement `handleTransferEvent` (idempotency check, load preferences, create notifications, write audit entry), `retryFailed` (`@Scheduled`), `send` (invoke `MessageSender` port, record `DeliveryAttempt`)
- [ ] C.8 `notification-service` `PreferenceService`: implement `upsertPreference`, `getPreference`
- [ ] C.9 `notification-service` service unit tests: mock all four ports; test channel routing, quiet-hours scheduling, retry backoff guard, idempotency check, audit entry write
- [ ] C.10 `payment-gateway-service` `InstructionService`: implement `acceptInstruction` (idempotency check, persist, return 202), `processSettlement` (called by rail simulator, write outbox event)

## D. Controllers & DTOs

- [ ] D.1 `account-service` controllers and DTOs: `AccountController` (`POST /api/v1/accounts`, `GET /api/v1/accounts`, `GET /api/v1/accounts/{id}`, `DELETE /api/v1/accounts/{id}`); `BalanceController` (`POST /api/v1/accounts/{id}/debit`, `POST /api/v1/accounts/{id}/credit`); `TransferExecuteController` (`POST /api/v1/transfers/execute`, `POST /api/v1/transfers/execute-debit`, `POST /api/v1/transfers/execute-credit`); request/response records + MapStruct mappers
- [ ] D.2 `account-service` `@WebMvcTest` tests: one test class per controller — happy path, validation errors, 404, 409, 422, idempotency replay
- [ ] D.3 `transfer-service` controllers and DTOs: `TransferController` (`POST /api/v1/transfers`, `GET /api/v1/transfers/{id}`); request/response records + mapper
- [ ] D.4 `transfer-service` `@WebMvcTest` tests: internal transfer 202 + 422 + idempotency; external transfer 202; GET 200 + 404
- [ ] D.5 `notification-service` controllers and DTOs: `PreferenceController` (`PUT /api/v1/preferences/{userId}`, `GET /api/v1/preferences/{userId}`); `NotificationHistoryController` (`GET /api/v1/notifications/{userId}`); records + mappers
- [ ] D.6 `notification-service` `@WebMvcTest` tests: preference upsert + get; history list + empty list
- [ ] D.7 `payment-gateway-service` controllers and DTOs: `InstructionController` (`POST /api/v1/instructions`, `GET /api/v1/instructions/{transferId}`); request/response records + mapper
- [ ] D.8 `payment-gateway-service` `@WebMvcTest` tests: accept 202 + idempotency; GET 200 + 404; validation 400
- [ ] D.9 `account-service` `GlobalExceptionHandler`: map `InsufficientFundsException` → 422, `AccountClosedException` → 409, `AccountNotFoundException` → 404, `ConstraintViolationException` → 400
- [ ] D.10 `transfer-service` `GlobalExceptionHandler`: map resilience exceptions (`BulkheadFullException`, `CallNotPermittedException`) → 503; `TransferNotFoundException` → 404
- [ ] D.11 `notification-service` `GlobalExceptionHandler`: `PreferenceNotFoundException` → 404
- [ ] D.12 `payment-gateway-service` `GlobalExceptionHandler`: `DuplicateInstructionException` → 202 (idempotent), `InstructionNotFoundException` → 404

## E. Cross-cutting

- [ ] E.1 `X-Correlation-ID` filter in each service: `OncePerRequestFilter` that reads or generates a correlation ID and puts it in MDC and response header
- [ ] E.2 Logback JSON encoder config (`logback-spring.xml`) for each service: MDC fields `correlationId`, `service`, `traceId` in every log line
- [ ] E.3 OpenTelemetry auto-instrumentation: add OTel Java agent as a JVM arg in each service's Helm Deployment pod spec
- [ ] E.4 Micrometer Prometheus registry: add `micrometer-registry-prometheus` dep to each service; verify `/actuator/prometheus` endpoint is accessible
- [ ] E.5 Custom Micrometer counter `transfer_saga_state_total` tagged with `state` in `TransferService` on each saga state transition
- [ ] E.6 `FakeMessageSender` implementation for notification-service (local profile): logs channel + recipient + content at INFO; `SendGridEmailSender` and `TwilioSmsSender` stub classes (prod profile, throw `UnsupportedOperationException`)
- [ ] E.7 Spring profile wiring in `NotificationConfig`: `@Bean @Profile("local")` for `FakeMessageSender`; `@Bean @Profile("prod")` for real adapters
- [ ] E.8 `application.yml` for each service: DB URL, Pub/Sub emulator host, service URLs — all via `${ENV_VAR:default}` pattern for K8s ConfigMap injection
- [ ] E.9 ADR documents: create `docs/adr/ADR-001-outbox-vs-cdc.md` through `docs/adr/ADR-006-helm-umbrella-vs-kustomize.md` (one file per ADR listed in design)

## Build & verify

- [ ] BV.1 `account-service` full `./gradlew account-service:check` passes (Spotless, Checkstyle, PMD, ArchUnit, coverage ≥ 70%)
- [ ] BV.2 `transfer-service` full `./gradlew transfer-service:check` passes
- [ ] BV.3 `notification-service` full `./gradlew notification-service:check` passes
- [ ] BV.4 `payment-gateway-service` full `./gradlew payment-gateway-service:check` passes
- [ ] BV.5 All four services build container images: `./gradlew jibDockerBuild` succeeds for each service
- [ ] BV.6 Helm umbrella chart: create `helm/hexabank/Chart.yaml`, `helm/hexabank/values.yaml`, `helm/hexabank/values-local.yaml`; subcharts for each service (`helm/hexabank/charts/<service>/`); PostgreSQL StatefulSet + Service per service; Pub/Sub emulator Deployment + Service + startup script ConfigMap
- [ ] BV.7 Prometheus Deployment + ConfigMap (scrape config for all four service pods); Grafana Deployment + Service (NodePort) + provisioned data source + dashboard ConfigMaps
- [ ] BV.8 `helm lint helm/hexabank/ -f helm/hexabank/values-local.yaml` passes with no errors
- [ ] BV.9 End-to-end smoke test on OrbStack: `helm install hexabank ...`, wait for all pods Ready, run `./gradlew e2eSmokeTest` or manual curl sequence: create account → internal transfer → verify balance + notification audit entry

## OpenSpec finalization

- [ ] OS.1 Mark change complete: `openspec archive hexabank`
- [ ] OS.2 Verify archived specs merged into `openspec/specs/account-management/spec.md`, `internal-transfer/spec.md`, etc.
- [ ] OS.3 Update `AGENTS.md` Services table with all four services (module path + purpose)
