> Implementation is sliced **by capability / user-visible feature**, in the order each slice can ship on its own. Every feature slice carries its own Flyway migration (if it introduces a table), domain types, ports, adapters, services, controllers, DTOs, mappers, event emission, OpenAPI, and tests. Cross-cutting infrastructure that has no user-facing endpoint (outbox publisher, idempotency guard, shared kernel) is sliced as standalone capabilities so later feature slices can plug into stable contracts.

## 1. Foundations (no business logic)

- [ ] 1.1 Run `scripts/new-service.sh account-service` (or invoke the `new-service` skill) to scaffold `services/account-service/` with `build.gradle`, `application.yml`, `AccountServiceApplication.java`, ArchUnit convention test, and `settings.gradle` registration
- [ ] 1.2 Confirm package layout matches ADR-0002: `ro.vspac.accountservice.{model, port, persistence, messaging, exception, config, <feature>}`
- [ ] 1.3 Add new aliases to `gradle/libs.versions.toml`: `spring-boot-starter-data-jpa`, `flyway-core`, `spring-boot-starter-aop`, `spring-cloud-gcp-pubsub` (or chosen Pub/Sub starter), `micrometer-tracing-bridge-otel` (if not transitively present), `instancio-junit`, `wiremock-standalone`
- [ ] 1.4 Wire `flyway` and `spring-boot-starter-data-jpa` into `services/account-service/build.gradle` using `libs.<alias>` (never raw coordinates)
- [ ] 1.5 Regenerate `gradle.lockfile` for the new module (`./gradlew :services:account-service:dependencies --write-locks`)
- [ ] 1.6 Configure `lock_timeout=5s` and `statement_timeout=10s` via `application.yml` or a `@Configuration` bean
- [ ] 1.7 Add Spring profiles `local`, `test`, `prod` with profile-specific `application-<profile>.yml`
- [ ] 1.8 Author ADR `docs/adr/0003-cursor-pagination-for-ledger-endpoints.md` via `adr-new` documenting Decision D12 from `design.md`
- [ ] 1.9 Update root `AGENTS.md` to register `account-service` in the (currently empty) services list
- [ ] 1.10 Add base `IntegrationTest` class wiring a Testcontainers Postgres
- [ ] 1.11 Springdoc OpenAPI configuration: confirm `/v3/api-docs` and `/swagger-ui.html` are exposed
- [ ] 1.12 Configure `management.server.port` separately from `server.port` per D20; document that the management port has no auth in v1 and MUST NOT be Internet-reachable (operator-network ingress only)

## 2. Shared kernel (used by every feature slice)

- [ ] 2.1 Add value object `Money(long minorUnits, Currency currency)` in `model/` with `plus`, `minus`, `negate`, `isNegative`, `isZero`, `compareTo`
- [ ] 2.2 Add `Currency` value type wrapping an ISO-4217 code; static factory uses `java.util.Currency.getInstance(code)` and rejects unknown codes
- [ ] 2.3 Add typed id wrappers (records): `AccountId`, `LedgerEntryId`, `CustomerId`, `IdempotencyKey`
- [ ] 2.4 Add `MoneyDto` ↔ `Money` MapStruct mapper that validates decimal scale against `currency.getDefaultFractionDigits()` and rejects mismatches with `INVALID_AMOUNT`
- [ ] 2.5 Add base `AccountServiceException` and concrete subclasses for every error code in `proposal.md` (`AccountNotFoundException`, `AccountFrozenException`, `AccountClosedException`, `InsufficientFundsException`, `CurrencyMismatchException`, `UnsupportedPatchFieldsException`, `AlreadyReversedException`, `OverdraftLowerThanUsedException`, `InvalidStateTransitionException`, `InvalidAmountException`, `InvalidDisplayNameException`, `InvalidCurrencyException`, `InvalidOverdraftLimitException`, `NonZeroBalanceOnCloseException`, `OverLimitException`, `IdempotencyKeyConflictException`, `ResourceBusyException`)
- [ ] 2.6 `GlobalExceptionHandler` (`@ControllerAdvice`) mapping every exception to an RFC 9457 `ProblemDetail` (`Content-Type: application/problem+json`, per [.claude/rules/controllers.md](../../../../.claude/rules/controllers.md)) with the spec's HTTP status; on `ResourceBusyException` the 503 response MUST include a `Retry-After: 1` header (seconds)
- [ ] 2.7 `X-Principal` filter populating a request-scoped `PrincipalContext` bean; rejects missing header on mutating endpoints with `400 Bad Request`
- [ ] 2.8 Unit tests for `Money`, `Currency`, `MoneyDto` mapper round-trip, and `GlobalExceptionHandler` mapping table (including the `Retry-After` header on 503)
- [ ] 2.9 Architecture tests (ArchUnit) verifying: model has no Spring/JPA/jakarta.validation imports; ports end with `Port`; no `@Autowired` on fields; no `@Component`/`@Service`; no `System.out`

## 3. Outbox infrastructure (cross-cutting, no endpoint)

- [ ] 3.1 Flyway `V001__outbox.sql`: columns per `outbox-events` spec — `id UUID PK`, `event_type`, `schema_version SMALLINT`, `aggregate_id UUID NOT NULL`, `aggregate_seq_no BIGINT NOT NULL` (per-account event sequence, see D10), `payload JSONB`, `occurred_at TIMESTAMPTZ`, `published_at TIMESTAMPTZ NULL`, `attempt_count INT DEFAULT 0`, `last_error TEXT NULL`; `UNIQUE(aggregate_id, aggregate_seq_no)`; partial `INDEX(published_at, occurred_at) WHERE published_at IS NULL`
- [ ] 3.2 Define `OutboxPort` (insert event in same TX with the caller-supplied `aggregate_seq_no`, claim batch with `FOR UPDATE SKIP LOCKED`, mark published, mark DLQ-routed) and `EventPublisherPort` (publish to main + DLQ topics)
- [ ] 3.3 `OutboxJdbcAdapter` using `JdbcClient`; batch claim with `SELECT … FOR UPDATE SKIP LOCKED ORDER BY occurred_at, aggregate_seq_no LIMIT 100`
- [ ] 3.4 `PubSubEventPublisherAdapter` implementing `EventPublisherPort`; **MUST** set the row's `aggregate_id` as the Pub/Sub ordering key on every published message so subscribers with ordering-key delivery observe per-account events in publish order without buffering
- [ ] 3.5 Sealed interface `AccountEvent` (or enum) listing the event-type catalog (12 types): `account.opened`, `account.frozen`, `account.unfrozen`, `account.closed`, `account.closed_with_residual`, `account.credited`, `account.debited`, `account.reversed`, `account.reversal_overdraft_breach`, `account.interest_charged`, `account.overdraft_limit_changed`, `account.display_name_changed`. Compile-time rejection of unknown types.
- [ ] 3.6 `OutboxPollerJob` `@Scheduled(fixedDelayString="${account-service.outbox.poll-interval:PT0.2S}")`; batches up to `100`; on failure increments `attempt_count` + `last_error`; on `attempt_count >= max-attempts` routes to DLQ with `dlqReason`
- [ ] 3.7 `OutboxRetentionJob` `@Scheduled` daily; deletes rows where `published_at < NOW() - 7d`, batched
- [ ] 3.8 `outbox.lag.gauge` Micrometer gauge sampled at `10s`; `outbox.publish.duration` histogram; `outbox.dlq.count` counter. Default alert threshold (`outbox.lag.gauge > 1000 for >5 min`) documented in the runbook (15.4)
- [ ] 3.9 Pub/Sub topic + DLQ names exposed as configurable properties (`account-service.events.topic`, `account-service.events.dlq-topic`)
- [ ] 3.10 Local-dev `docker-compose.yml` (Postgres + Pub/Sub emulator) under `services/account-service/local-dev/`
- [ ] 3.11 Testcontainers Pub/Sub emulator wired in test profile via `@Bean`
- [ ] 3.12 Document the consumer contract in `services/account-service/README.md`: at-least-once delivery, dedupe on `eventId`, enable ordering-key delivery, gap-buffer pattern (wait briefly for missing `aggregateSeqNo`, then fall back to REST query for resync), cross-account ordering NOT guaranteed
- [ ] 3.13 Integration tests: poller publishes happy path with `aggregate_id` as ordering key (assert on the emulator's recorded metadata); `SKIP LOCKED` allows two parallel pollers; failure increments `attempt_count`; DLQ after max attempts; retention prunes 7d+ rows; lag gauge reflects backlog; gap-buffer pattern works against the emulator

## 4. Idempotency infrastructure (cross-cutting, no endpoint)

- [ ] 4.1 Flyway `V002__idempotency_record.sql`: columns per `idempotency` spec; `UNIQUE(principal, idempotency_key)`; partial `INDEX(expires_at) WHERE state = 'COMPLETED'`
- [ ] 4.2 Define `IdempotencyPort` (`tryAcquireInFlight`, `complete`, `fetch`, `purgeExpired`, `countExpiredBacklog`)
- [ ] 4.3 `IdempotencyRecordJdbcAdapter` using `JdbcClient`; `INSERT … ON CONFLICT DO NOTHING` for `tryAcquireInFlight`
- [ ] 4.4 `IdempotencyKeyHeaderArgumentResolver` (or filter) reading and validating the `Idempotency-Key` header (≤255 chars, non-empty)
- [ ] 4.5 `RequestCanonicalizer` bean: dedicated Jackson `ObjectMapper` configured with `MapperFeature.SORT_PROPERTIES_ALPHABETICALLY=true`, `JsonInclude.Include.ALWAYS`, `DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS=true`, `JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN=true`. Produces UTF-8 bytes for SHA-256 hashing per `idempotency` spec "Request canonicalization for hashing"
- [ ] 4.6 `IdempotencyGuard` service: canonicalize via `RequestCanonicalizer`, SHA-256 hash, query existing record, return typed result `{NEW | REPLAY(cachedResponse) | CONFLICT_BODY | IN_FLIGHT}`
- [ ] 4.7 AOP aspect or explicit-wrap helper to apply the guard at the controller boundary (pick one approach; document in README)
- [ ] 4.8 `IdempotencyCleanupJob` `@Scheduled` hourly, batched delete (1000 rows/iter) of expired rows. Emits `idempotency.cleanup.purged.count` counter on each purged row. Samples `idempotency.expired.backlog.gauge` at the start of each run; logs at WARN if the gauge exceeds `account-service.idempotency.backlog-threshold` (default `100000`) for two consecutive runs (signals the hourly cadence cannot keep up with insert rate)
- [ ] 4.9 `idempotency.replay.count` counter with `endpoint` tag
- [ ] 4.10 Map idempotency errors via `GlobalExceptionHandler`: missing/empty header → `400`, body mismatch → `422`, in-flight → `409`, all with `type=https://api.project-seed.dev/problems/idempotency-key-conflict`
- [ ] 4.11 Unit tests for `RequestCanonicalizer`: same content different key order → identical hash; numeric scale preserved (`"100.00"` ≠ `"100.0"`); explicit `null` vs missing field → different hash; array order preserved (semantic)
- [ ] 4.12 Unit tests for `IdempotencyGuard` decision table covering NEW / REPLAY / CONFLICT_BODY / IN_FLIGHT
- [ ] 4.13 Integration tests: replay returns cached response with no duplicate side effects; differing body returns 422; in-flight returns 409; distinct principals share a key independently; cleanup purges expired in batches of 1000; backlog-threshold WARN fires when configured low

## 5. Feature: Open / Get / List account

- [ ] 5.1 Flyway `V003__account.sql`: `account(id UUID PK, customer_id, currency CHAR(3), display_name, status, balance_minor BIGINT, overdraft_limit_minor BIGINT, next_event_seq BIGINT NOT NULL DEFAULT 1, opened_at TIMESTAMPTZ, closed_at TIMESTAMPTZ NULL, version BIGINT)` with `INDEX(customer_id)`. **NOTE**: per D3, no CHECK constraint on `balance_minor` — reversal/interest may legitimately push past the limit; the constraint lives on `ledger_entry` instead (with carve-out for REVERSAL/INTEREST types).
- [ ] 5.2 Add domain entity `Account` (`@Builder(toBuilder=true)` Lombok) and enum `AccountStatus { OPEN, FROZEN, CLOSED }` with `transitionTo(next)` enforcing allowed transitions (D8)
- [ ] 5.3 Define `AccountPersistencePort`: `findById`, `findByIdForUpdate(id)` (acquires pessimistic lock on the account row AND atomically returns the assigned `aggregate_seq_no` for the next outbox emission by reading + incrementing `next_event_seq` in the same query), `save`, `list(filters, pageable)`
- [ ] 5.4 Define `CustomerPort` and wire an always-valid stub bean in `config/`
- [ ] 5.5 `AccountJpaEntity` + Spring Data JPA repository implementing `AccountPersistencePort`; use `LockModeType.PESSIMISTIC_WRITE` for `findByIdForUpdate` plus a custom query that bumps `next_event_seq`
- [ ] 5.6 MapStruct mapper between `AccountJpaEntity` and domain `Account`
- [ ] 5.7 `openaccount/` feature package: `OpenAccountService`, `OpenAccountController` (`POST /api/v1/accounts`), `OpenAccountRequest`, `OpenAccountResponse`, MapStruct mapper
  - v1: requires `customerId` + `currency`; optional `displayName`, `overdraftLimitMinor` (default `0`); validates currency + limit; rejects unknown ISO-4217 codes; uses `CustomerPort` (always-valid stub)
  - `openingDeposit` field accepted in the request shape but **rejected with a clear error** until slice 9 lights up ledger machinery (keeps the wire contract stable from day 1)
  - Emits `account.opened` (`aggregateSeqNo=1`) via outbox in the same transaction
  - Wrapped by idempotency guard
- [ ] 5.8 `getaccount/` feature package: `GetAccountService`, `GetAccountController` (`GET /api/v1/accounts/{id}`), `AccountResponse`
- [ ] 5.9 `listaccounts/` feature package: `ListAccountsService`, `ListAccountsController` (`GET /api/v1/accounts`) with `Pageable`, optional filters `customerId`, `status`, `currency` (AND-combined), default sort `openedAt DESC`, default page size `50`, maximum page size `200` (values above MUST be clamped)
- [ ] 5.10 OpenAPI `@Operation` + `@ApiResponse` annotations with request/response examples for each endpoint
- [ ] 5.11 Unit tests for each service with mocked outbound ports
- [ ] 5.12 Integration tests: minimal-open happy path emits exactly one `account.opened` (`aggregateSeqNo=1`); invalid currency → 422 `INVALID_CURRENCY`; negative overdraft → 422 `INVALID_OVERDRAFT_LIMIT`; opening-deposit-rejected stub error; get-by-id happy path + 404 `ACCOUNT_NOT_FOUND`; list with `customerId` filter; default page size 50; page-size clamp at 200; idempotent open replay
- [ ] 5.13 BDD: "Customer opens an account and retrieves it" (open → get) Cucumber feature
- [ ] 5.14 Instancio blueprints for `Account` under `shared/test-fixtures/account/` (or `services/account-service/src/test-fixtures/`)

## 6. Feature: Freeze / Unfreeze account

- [ ] 6.1 Add enum `FreezeReason { SUSPECTED_FRAUD, COURT_ORDER, KYC_INCOMPLETE, OPERATIONAL, OTHER }`
- [ ] 6.2 `freezeaccount/` feature package: `FreezeAccountService`, `FreezeAccountController` (`POST /api/v1/accounts/{id}/freeze`), request/response records, mapper
  - Wraps with idempotency guard
  - Uses `findByIdForUpdate` (which also returns the assigned `aggregateSeqNo`)
  - Validates current status is `OPEN`; emits `account.frozen` with the assigned `aggregateSeqNo` via outbox in the same TX
- [ ] 6.3 `unfreezeaccount/` feature package: `UnfreezeAccountService`, `UnfreezeAccountController` (`POST /api/v1/accounts/{id}/unfreeze`)
  - Validates current status is `FROZEN`; emits `account.unfrozen`
- [ ] 6.4 OpenAPI annotations + examples for both endpoints
- [ ] 6.5 Unit tests for both services with mocked ports
- [ ] 6.6 Integration tests: freeze open → 200 + event with monotonic `aggregateSeqNo`; freeze already-frozen replay returns cached response; invalid reason → 422; unfreeze frozen → 200 + event; unfreeze open → 409 `INVALID_STATE_TRANSITION`; freeze on closed → 409 `INVALID_STATE_TRANSITION`; lock-timeout simulation → 503 `RESOURCE_BUSY` with `Retry-After: 1` header

## 7. Feature: Close account

- [ ] 7.1 `closeaccount/` feature package: `CloseAccountService`, `CloseAccountController` (`POST /api/v1/accounts/{id}/close`)
  - Wraps with idempotency guard
  - Uses `findByIdForUpdate`
  - Enforces `balanceMinor == 0`; otherwise `409 NON_ZERO_BALANCE_ON_CLOSE`
  - Transitions `OPEN→CLOSED` or `FROZEN→CLOSED`; `CLOSED` is terminal
  - Sets `closedAt = Instant.now()`
  - Emits `account.closed` with the assigned `aggregateSeqNo` via outbox in the same TX
- [ ] 7.2 OpenAPI annotations + examples
- [ ] 7.3 Unit tests with mocked ports
- [ ] 7.4 Integration tests: close with zero balance → 200 + event + `closedAt` set; close with non-zero balance → 409 `NON_ZERO_BALANCE_ON_CLOSE`; idempotent close replay; reopen attempt (unfreeze on closed) → 409 `INVALID_STATE_TRANSITION`

## 8. Feature: PATCH account (overdraftLimit, displayName)

- [ ] 8.1 `patchaccount/` feature package: `PatchAccountService`, `PatchAccountController` (`PATCH /api/v1/accounts/{id}`) accepting `application/merge-patch+json`
  - Wraps with idempotency guard
  - Uses `findByIdForUpdate`
  - Patchable fields: `overdraftLimitMinor`, `displayName` only; any other JSON key (including immutable `currency`, `status`, or arbitrary unknown keys) MUST be rejected with `422 UNSUPPORTED_PATCH_FIELDS`
  - `null` on a field = no change; empty `displayName` → `422 INVALID_DISPLAY_NAME`
  - Lowering `overdraftLimitMinor` below `|min(0, balanceMinor)|` → `422 OVERDRAFT_LOWER_THAN_USED`
  - Emits `account.overdraft_limit_changed` and/or `account.display_name_changed` (only for fields whose value actually changes) in the same TX
  - **No-op PATCH** (every patch field equals current value or is null): still create the idempotency record (so retries return the cached response) but emit no outbox event; return `200 OK` with the unchanged resource
- [ ] 8.2 OpenAPI annotations + examples; document the merge-patch content type AND the 24-hour idempotency-key retry contract in each mutating endpoint's description
- [ ] 8.3 Unit tests covering each patch combination, including unknown-field rejection and no-op behavior
- [ ] 8.4 Integration tests: raise overdraft → event emitted; lower below used → 422; change display name → event emitted; empty display name → 422; PATCH `currency` → 422 `UNSUPPORTED_PATCH_FIELDS`; PATCH `{"foo":"bar"}` → 422 `UNSUPPORTED_PATCH_FIELDS`; no-op PATCH (`displayName` patched to current value) → 200 + idempotency record present + zero outbox events emitted; PATCH on closed → 409; idempotent PATCH replay returns cached response

## 9. Feature: Credit (and openingDeposit support on Open)

- [ ] 9.1 Flyway `V004__ledger_entry.sql`: columns per `ledger` spec including `effective_overdraft_limit_minor BIGINT NOT NULL` (copy of the account's `overdraft_limit_minor` captured at insert time so the CHECK constraint is row-local); `PRIMARY KEY (account_id, seq_no)` (composite, account-first per D11 rationale — do not change without revisiting D4 and reconciliation); partial `UNIQUE(account_id, idempotency_key) WHERE idempotency_key IS NOT NULL`; partial `UNIQUE(correlation_id) WHERE type = 'REVERSAL'`; `INDEX(account_id, posted_at DESC)`; FK to `account(id)`; `CHECK (type IN ('REVERSAL', 'INTEREST') OR balance_after_minor >= -effective_overdraft_limit_minor)` — REVERSAL and INTEREST rows bypass the constraint per D13/D14
- [ ] 9.2 Add domain entity `LedgerEntry` (record), enum `LedgerEntryType { CREDIT, DEBIT, REVERSAL, INTEREST }`
- [ ] 9.3 Define `LedgerPersistencePort`: `insert(entry)` (entry carries the `effective_overdraft_limit_minor` captured from the locked account snapshot), `findById`, `findByAccountAndIdempotencyKey`, `nextSeqNo(accountId)` invoked inside the locked critical section
- [ ] 9.4 `LedgerEntryJdbcAdapter` using `JdbcClient` (raw SQL chosen per design D11). The adapter MUST catch the partial `UNIQUE(correlation_id) WHERE type='REVERSAL'` constraint violation and surface it as a domain-typed exception so the controller can map to `409 ALREADY_REVERSED` (see 11.1)
- [ ] 9.5 Add service-level config `account-service.limits.max-single-credit-minor` (default `100_000_000`)
- [ ] 9.6 `creditaccount/` feature package: `CreditAccountService`, `CreditAccountController` (`POST /api/v1/accounts/{id}/credit`), `CreditRequest`, `LedgerEntryResponse`, mapper
  - Wraps with idempotency guard
  - Uses `findByIdForUpdate` on account (also returns next `aggregateSeqNo`)
  - Rejects `CLOSED` (409 `ACCOUNT_CLOSED`); allowed on `OPEN` and `FROZEN`
  - Validates currency match, positive amount, decimal scale, per-op cap (`OVER_LIMIT`)
  - Computes `seqNo = nextSeqNo(accountId)`, inserts `CREDIT` row with `effective_overdraft_limit_minor` copied from the locked account, updates cached balance, emits `account.credited` event carrying the assigned `aggregateSeqNo` and the row's ledger `seqNo` in the payload — all in one TX
  - Records `actorId` from `PrincipalContext`
- [ ] 9.7 Extend `OpenAccountService` (from slice 5.7) to accept `openingDeposit` end-to-end: if present, post the first `CREDIT` ledger row with `seqNo=1` and `idempotencyKey = <open-request's Idempotency-Key>` (so a replay of the open never produces a second credit) in the same TX as the account insert; emit BOTH `account.opened` (`aggregateSeqNo=1`) AND `account.credited` (`aggregateSeqNo=2`) events. Remove the "rejected" stub error from slice 5.7.
- [ ] 9.8 `account.credit.count` counter (tags: `currency`, `outcome`)
- [ ] 9.9 OpenAPI annotations + examples; surface the 24-hour idempotency-key retry contract in the endpoint description
- [ ] 9.10 Unit tests for `CreditAccountService` with mocked ports, including `effective_overdraft_limit_minor` propagation
- [ ] 9.11 Integration tests: credit on open → ledger row + cached balance match + `account.credited` event; credit on frozen → allowed; credit on closed → 409 `ACCOUNT_CLOSED`; non-positive amount → 422 `INVALID_AMOUNT`; wrong decimal scale → 422 `INVALID_AMOUNT`; currency mismatch → 422 `CURRENCY_MISMATCH`; over cap → 422 `OVER_LIMIT`; idempotent replay → no duplicate row/event; opening deposit at open posts `seqNo=1` with `idempotencyKey` equal to the open request's key and emits BOTH `account.opened` and `account.credited` with consecutive `aggregateSeqNo` (1 and 2)
- [ ] 9.12 BDD: "Customer deposits money and sees updated balance" feature

## 10. Feature: Debit

- [ ] 10.1 Add service-level config `account-service.limits.max-single-debit-minor` (default `100_000_000`)
- [ ] 10.2 `debitaccount/` feature package: `DebitAccountService`, `DebitAccountController` (`POST /api/v1/accounts/{id}/debit`), DTOs, mapper
  - Wraps with idempotency guard
  - Uses `findByIdForUpdate` (returns next `aggregateSeqNo`)
  - Rejects `FROZEN` (409 `ACCOUNT_FROZEN`) and `CLOSED` (409 `ACCOUNT_CLOSED`)
  - Validates currency match, positive amount, decimal scale, per-op cap
  - Computes prospective `balanceAfterMinor = balance - amount`; if `< -overdraftLimitMinor` → 409 `INSUFFICIENT_FUNDS`
  - Inserts `DEBIT` row with `effective_overdraft_limit_minor` snapshot, updates cached balance, emits `account.debited` — same TX
- [ ] 10.3 `account.debit.count` counter (tags: `currency`, `outcome`)
- [ ] 10.4 OpenAPI annotations + examples
- [ ] 10.5 Unit tests
- [ ] 10.6 Integration tests: debit within balance; debit using overdraft (within limit); debit exceeding overdraft → 409 `INSUFFICIENT_FUNDS`; debit on frozen → 409 `ACCOUNT_FROZEN`; debit on closed → 409 `ACCOUNT_CLOSED`; over cap → 422 `OVER_LIMIT`; idempotent replay; concurrent debit×2 of full balance — exactly one succeeds, the loser receives either 503 `RESOURCE_BUSY` (with `Retry-After: 1`) if the lock timeout fires or 409 `INSUFFICIENT_FUNDS` if it acquires the lock second
- [ ] 10.7 BDD: "Customer withdraws money" and "Customer is denied withdrawal beyond overdraft" features

## 11. Feature: Reversal

- [ ] 11.1 `reverseentry/` feature package: `ReverseEntryService`, `ReverseEntryController` (`POST /api/v1/accounts/{id}/reversal`), `ReversalRequest`, `LedgerEntryResponse`
  - Wraps with idempotency guard
  - Uses `findByIdForUpdate`
  - Loads `original` by id; rejects if `original.type == REVERSAL` → 409 `ALREADY_REVERSED` (application-layer guard)
  - Inserts new `REVERSAL` row with `signedAmount = -original.signedAmount`, `correlationId = original.id`. REVERSAL rows bypass the CHECK constraint (D3 carve-out) so corrections can push past overdraft
  - DB partial `UNIQUE(correlation_id) WHERE type='REVERSAL'` enforces double-reversal protection. The JDBC adapter (9.4) catches the violation; the application MUST map it to `409 ALREADY_REVERSED` — same error code as the application-layer guard so callers see consistent semantics
  - Allowed across all statuses (including `CLOSED`); on CLOSED with non-zero post-reversal balance, additionally emits `account.closed_with_residual` for the operator-workflow consumer
  - If new `balanceAfterMinor < -overdraftLimitMinor`: still post the row and additionally enqueue `account.reversal_overdraft_breach` warning event
  - The reversal request's `Idempotency-Key` lands on the row's `idempotencyKey`; the assigned `aggregateSeqNo` lands on the outbox event(s)
- [ ] 11.2 `account.reversal.count` counter (tag: `outcome`)
- [ ] 11.3 OpenAPI annotations + examples
- [ ] 11.4 Unit tests
- [ ] 11.5 Integration tests: reverse a credit (balance + ledger + event); reverse a debit; double reversal (same Idempotency-Key) → 409 `ALREADY_REVERSED` via idempotency replay; double reversal (different Idempotency-Keys, same `originalEntryId`) → 409 `ALREADY_REVERSED` via DB unique-constraint mapping; reversal of a reversal → 409 `ALREADY_REVERSED`; reversal on closed account with zero post-reversal balance allowed (only `account.reversed` emitted); reversal on closed account with non-zero post-reversal balance → `account.reversed` AND `account.closed_with_residual` events both enqueued; reversal that breaches overdraft → succeeds + `account.reversal_overdraft_breach` event additionally enqueued; idempotent reversal replay

## 12. Feature: List ledger entries (statement)

- [ ] 12.1 Add `Cursor` codec: `Cursor.encode(long seqNo)` / `Cursor.decode(String)` returning `Optional<Long>`; base64-encoded JSON `{seq:<long>}`; rejects malformed input with `400`. The cursor encodes ONLY `seqNo` — filters are deliberately NOT part of the cursor (clients repeat them on each page)
- [ ] 12.2 Extend `LedgerPersistencePort` with `listEntries(accountId, cursor, limit, types, from, to)` returning entries in `seqNo DESC` order
- [ ] 12.3 Adapter SQL: `WHERE account_id = ? AND (cursor IS NULL OR seq_no < cursor) AND (types matches) AND (posted_at filters) ORDER BY seq_no DESC LIMIT ?`
- [ ] 12.4 `listentries/` feature package: `ListLedgerEntriesService`, `ListLedgerEntriesController` (`GET /api/v1/accounts/{id}/entries`), `LedgerEntriesResponse(entries, nextCursor)`
  - `limit` default `50`, max `200` (clamped)
  - Optional `type` (repeatable), `from` (inclusive `Instant`), `to` (exclusive `Instant`)
- [ ] 12.5 OpenAPI annotations + examples showing cursor pagination AND a clear note that filters (`type`, `from`, `to`) must be repeated on every subsequent page request — the cursor does not carry them
- [ ] 12.6 Unit tests for `Cursor` codec and the service
- [ ] 12.7 Integration tests: first page returns newest 50; cursor pagination stable under concurrent writes (no skips, no dups); `type` filter excludes other types within a page; `limit` clamped at 200; invalid cursor → 400; filter NOT carried across cursor (page 2 without the filter returns all types from that cursor onward)

## 13. Feature: Overdraft interest

- [ ] 13.1 Define `OverdraftInterestStrategy` outbound port in `port/` per the `overdraft-interest` spec; signature: `Money calculateInterest(AccountId accountId, Stream<LedgerEntry> entries, LocalDate periodStart, LocalDate periodEnd)`. Implementations MUST consume the `Stream` with try-with-resources and MUST NOT collect it into an in-memory `List` unless the period is bounded and small
- [ ] 13.2 Define `LedgerHistoryPort.stream(accountId, periodStart, periodEnd)` returning a closeable `Stream<LedgerEntry>` cursor over the period (used by the strategy to avoid materializing long histories)
- [ ] 13.3 `FlatRateOverdraftInterestStrategy` implementation; configured via `account-service.overdraft.rate` (default `0.10`); processes the entries stream day by day to compute end-of-day balance and accrue `|balance| * rate / 365` on negative days; rounds half-up to currency minor units once at the end
- [ ] 13.4 Bean wiring in `config/AccountServiceConfig.java`
- [ ] 13.5 `interestpost/` feature package: `PostOverdraftInterestService`, `OverdraftInterestJob` `@Scheduled(cron="0 5 0 1 * *", zone="UTC")`
  - Queries all `OPEN`/`FROZEN` accounts with any overdraft activity in the prior month (SQL `EXISTS` over ledger)
  - For each, opens the streaming `LedgerHistoryPort` for the period (try-with-resources) and invokes the strategy
  - If returned amount > 0, posts an `INTEREST` ledger row — type discriminator `INTEREST`, NOT `DEBIT`; negative `signedAmountMinor` makes it debt-increasing — with `actorId="system:overdraft-interest"` and `idempotencyKey="interest:<accountId>:<YYYY-MM>"`. The CHECK constraint carve-out (D3) admits the insert even when it would push past `-overdraft_limit` (compounding overdraft is the point of overdraft interest)
  - Emits `account.interest_charged` in the same TX with payload carrying `seqNo` (the ledger row's per-account seqNo), `entryId`, `period: {from, to}` (`LocalDate`s), `amountMinor`, `currency`, `balanceAfterMinor`, `apr: 0.10` (decimal fraction, NOT `ratePct`), `dayCount: "ACT/365"`
- [ ] 13.6 Map duplicate-key violations on the interest idempotency key to a no-op success path with `INFO` log (rerun safety)
- [ ] 13.7 `account.interest.posted.count` counter (tag: `currency`)
- [ ] 13.8 Unit tests for `FlatRateOverdraftInterestStrategy` (single day overdrawn; non-negative day contributes zero; multi-day rounded once at the end; rounding half-up); also verify the entries stream is closed even when the strategy throws
- [ ] 13.9 Integration tests: monthly job posts a single `INTEREST` row per (account, period); job rerun is no-op; account with no overdraft activity skipped; `FROZEN` accounts charged (despite the FROZEN-blocks-debits rule, which applies only to user-initiated `DEBIT` operations); `CLOSED` accounts skipped; event payload carries `period`, `apr: 0.10`, `dayCount: "ACT/365"`; INTEREST insert allowed below `-overdraft_limit_minor` (compounding overdraft)

## 14. Feature: Reconciliation

- [ ] 14.1 `reconciliation/` feature package: `ReconciliationJob` `@Scheduled(cron="0 0 2 * * *", zone="UTC")`. Each per-account check MUST run inside its own `REPEATABLE READ READ ONLY` transaction so the sum check and chain check observe the same snapshot (preventing false drift alerts from concurrent commits between the two queries) without holding one long TX for the whole job
- [ ] 14.2 Sum check per account; `WARN` log on drift with `accountId`, `expected`, `actual`; increment `reconciliation.drift.count` counter
- [ ] 14.3 Chain check per account streaming `seqNo` order; `WARN` log + `reconciliation.chain.violations.count` on violation
- [ ] 14.4 `reconciliation.run.duration` timer with `outcome` tag (`OK | DRIFT_DETECTED | FAILED`); `account.balance.drift.gauge` SET at end of run to the count of accounts observed with drift (gauges are set, not incremented)
- [ ] 14.5 Expose actuator endpoint to trigger the job ad hoc with the same logic; the endpoint MUST be exposed on the segregated `management.server.port` (configured in 1.12), NOT on the main HTTP port
- [ ] 14.6 Hard guard: read-only transaction so any write attempt fails fast with `TransientDataAccessResourceException`
- [ ] 14.7 Integration tests: healthy run reports `OK`; deliberately corrupt cached balance → run reports `DRIFT_DETECTED` and increments counter without modifying state; deliberately corrupt a `balance_after_minor` → chain violation logged; job throws → `FAILED` outcome; concurrent CREDIT committed between sum-check and chain-check phases → snapshot stable, NO false drift reported

## 15. Observability, documentation, and operability

- [ ] 15.1 Micrometer Tracing wired (Spring Boot 4.1 starter); span attributes include `account.id`, `idempotency.key`, `entry.seqNo`, `event.aggregateSeqNo` — never as metric labels
- [ ] 15.2 Confirm all metrics listed in `design.md` D20 are emitted: `account.credit.count`, `account.debit.count`, `account.reversal.count`, `account.interest.posted.count`, `account.balance.drift.gauge`, `outbox.lag.gauge`, `outbox.publish.duration`, `outbox.dlq.count`, `idempotency.replay.count`, `idempotency.cleanup.purged.count`, `idempotency.expired.backlog.gauge`, `reconciliation.run.duration`, `reconciliation.drift.count`, `reconciliation.chain.violations.count`
- [ ] 15.3 `services/account-service/README.md`: endpoint summary, required headers (`X-Principal`, `Idempotency-Key`), 24-hour idempotency-key retry contract, Spring profiles, local-dev quickstart, consumer-contract section (at-least-once, dedupe-on-`eventId`, enable ordering-key delivery, gap-buffer pattern, no cross-account ordering), links to specs and design
- [ ] 15.4 Runbook `docs/runbooks/account-service-on-call.md` from template. Required alerts with playbooks: `account.balance.drift.gauge > 0` (sum/chain mismatch — investigate before next reconciliation), `outbox.lag.gauge > 1000 for >5 min` (publisher degradation), `outbox.dlq.count` increasing (events failing repeatedly), `idempotency.expired.backlog.gauge > 100000` (cleanup cadence insufficient — tune interval or batch size)
- [ ] 15.5 Verify [docs/conventions/CONVENTIONS.md](../../../docs/conventions/CONVENTIONS.md) ADR table includes ADR-0003 (cursor pagination)
- [ ] 15.6 Manual OpenAPI walkthrough in Swagger UI to confirm all endpoints, schemas, examples, and the 24-hour idempotency-key retry contract render correctly on every mutating endpoint

## 16. Build & lint hygiene

- [ ] 16.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 16.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 16.3 `./gradlew :services:account-service:test`
- [ ] 16.4 `./gradlew checkGradleVersions`
- [ ] 16.5 `./gradlew :services:account-service:buildHealth` clean
- [ ] 16.6 `scripts/lint.sh` clean
- [ ] 16.7 `./gradlew :services:account-service:jibDockerBuild` produces a local image
- [ ] 16.8 Commit messages follow Conventional Commits; consider one commit per feature slice (1.x, 2.x, …) for reviewability

## 17. OpenSpec finalization

- [ ] 17.1 `openspec status --change "add-account-service"` reports all artifacts done
- [ ] 17.2 After implementation and merge, run `/opsx:archive add-account-service` to move the change to `openspec/changes/archive/` and sync deltas into `openspec/specs/`
