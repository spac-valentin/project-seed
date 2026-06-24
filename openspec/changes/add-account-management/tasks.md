> This change introduces the account aggregate and its REST endpoints (open, get, list, freeze, unfreeze, close, PATCH). No money operations yet — credit/debit/reversal arrive with `add-ledger`.

## 1. Shared kernel (used by this change and every later change)

- [ ] 1.1 Add value object `Money(long minorUnits, Currency currency)` in `model/` with `plus`, `minus`, `negate`, `isNegative`, `isZero`, `compareTo`
- [ ] 1.2 Add `Currency` value type wrapping an ISO-4217 code; static factory uses `java.util.Currency.getInstance(code)` and rejects unknown codes
- [ ] 1.3 Add typed id wrappers (records): `AccountId`, `LedgerEntryId`, `CustomerId`, `IdempotencyKey`
- [ ] 1.4 Add `MoneyDto` ↔ `Money` MapStruct mapper that validates decimal scale against `currency.getDefaultFractionDigits()` and rejects mismatches with `INVALID_AMOUNT`
- [ ] 1.5 Add common error envelope record `ErrorResponse(String code, String message, List<Detail> details)` and `Detail` record
- [ ] 1.6 Add base `AccountServiceException` and concrete subclasses for every error code used by this change (`AccountNotFoundException`, `AccountFrozenException`, `AccountClosedException`, `CurrencyMismatchException`, `UnsupportedPatchFieldsException`, `OverdraftLowerThanUsedException`, `InvalidStateTransitionException`, `InvalidDisplayNameException`, `InvalidCurrencyException`, `InvalidOverdraftLimitException`, `NonZeroBalanceOnCloseException`, `ResourceBusyException`)
- [ ] 1.7 `GlobalExceptionHandler` (`@ControllerAdvice`) mapping every exception to `ErrorResponse` with the spec's HTTP status; on `ResourceBusyException` the 503 MUST include `Retry-After: 1` header
- [ ] 1.8 `X-Principal` filter populating a request-scoped `PrincipalContext` bean; rejects missing header on mutating endpoints with `400 Bad Request`
- [ ] 1.9 Unit tests for `Money`, `Currency`, `MoneyDto` mapper round-trip, and `GlobalExceptionHandler` mapping table (including `Retry-After` on 503)
- [ ] 1.10 Architecture tests (ArchUnit) verifying: model has no Spring/JPA/jakarta.validation imports; ports end with `Port`; no `@Autowired` on fields; no `@Component`/`@Service`; no `System.out`

## 2. Schema

- [ ] 2.1 Flyway `V00x__account.sql`: `account(id UUID PK, customer_id, currency CHAR(3), display_name, status, balance_minor BIGINT, overdraft_limit_minor BIGINT, next_event_seq BIGINT NOT NULL DEFAULT 1, opened_at TIMESTAMPTZ, closed_at TIMESTAMPTZ NULL, version BIGINT)` with `INDEX(customer_id)`. NOTE: no `CHECK` constraint on `balance_minor` (reversal/interest may legitimately push past the limit; the constraint lives on `ledger_entry` instead — see `add-ledger`).
- [ ] 2.2 Add `libs.versions.toml` aliases: `spring-boot-starter-data-jpa`, `flyway-core`
- [ ] 2.3 Wire into `services/account-service/build.gradle` via `libs.<alias>`
- [ ] 2.4 Configure `lock_timeout=5s` and `statement_timeout=10s` via `application.yml`

## 3. Domain + persistence

- [ ] 3.1 Add domain entity `Account` (`@Builder(toBuilder=true)` Lombok) and enum `AccountStatus { OPEN, FROZEN, CLOSED }` with `transitionTo(next)` enforcing allowed transitions
- [ ] 3.2 Define `AccountPersistencePort`: `findById`, `findByIdForUpdate(id)` (acquires pessimistic lock on the account row AND atomically returns the assigned `aggregate_seq_no` for the next outbox emission by reading + incrementing `next_event_seq` in the same query), `save`, `list(filters, pageable)`
- [ ] 3.3 Define `CustomerPort` and wire an always-valid stub bean in `config/`
- [ ] 3.4 `AccountJpaEntity` + Spring Data JPA repository implementing `AccountPersistencePort`; use `LockModeType.PESSIMISTIC_WRITE` for `findByIdForUpdate` plus a custom query that bumps `next_event_seq`
- [ ] 3.5 MapStruct mapper between `AccountJpaEntity` and domain `Account`
- [ ] 3.6 Add `FreezeReason` enum `{ SUSPECTED_FRAUD, COURT_ORDER, KYC_INCOMPLETE, OPERATIONAL, OTHER }`

## 4. Open / Get / List

- [ ] 4.1 `openaccount/` feature package: `OpenAccountService`, `OpenAccountController` (`POST /api/v1/accounts`), `OpenAccountRequest`, `OpenAccountResponse`, MapStruct mapper
  - Requires `customerId` + `currency`; optional `displayName`, `overdraftLimitMinor` (default `0`); validates currency + limit; rejects unknown ISO-4217 codes; uses `CustomerPort` stub
  - `openingDeposit` field accepted in the request shape but **rejected with a clear error** until `add-ledger` lights up ledger machinery (keeps the wire contract stable from day one)
  - Emits `account.opened` (`aggregateSeqNo=1`) via the outbox contract from `add-outbox-events`
  - Wrapped by the idempotency guard from `add-idempotency`
- [ ] 4.2 `getaccount/` feature package: `GetAccountService`, `GetAccountController` (`GET /api/v1/accounts/{id}`), `AccountResponse`
- [ ] 4.3 `listaccounts/` feature package: `ListAccountsService`, `ListAccountsController` (`GET /api/v1/accounts`) with `Pageable`, optional filters `customerId`, `status`, `currency` (AND-combined), default sort `openedAt DESC`, default page size `50`, max `200` (values above clamped)
- [ ] 4.4 OpenAPI annotations + examples for each endpoint; surface the 24-hour idempotency-key retry contract on POST endpoints
- [ ] 4.5 Unit tests for each service with mocked outbound ports
- [ ] 4.6 Integration tests: minimal-open happy path emits exactly one `account.opened` (`aggregateSeqNo=1`); invalid currency → 422 `INVALID_CURRENCY`; negative overdraft → 422 `INVALID_OVERDRAFT_LIMIT`; opening-deposit-rejected stub error; get-by-id happy path + 404 `ACCOUNT_NOT_FOUND`; list with `customerId` filter; default page size 50; page-size clamp at 200; idempotent open replay
- [ ] 4.7 Instancio blueprints for `Account` under `shared/test-fixtures/account/`

## 5. Freeze / Unfreeze

- [ ] 5.1 `freezeaccount/` feature package: `FreezeAccountService`, `FreezeAccountController` (`POST /api/v1/accounts/{id}/freeze`)
  - Wraps with idempotency guard, uses `findByIdForUpdate`, validates current status is `OPEN`, emits `account.frozen` with the assigned `aggregateSeqNo`
- [ ] 5.2 `unfreezeaccount/` feature package: `UnfreezeAccountService`, `UnfreezeAccountController` (`POST /api/v1/accounts/{id}/unfreeze`)
  - Validates current status is `FROZEN`, emits `account.unfrozen`
- [ ] 5.3 OpenAPI annotations + examples for both endpoints
- [ ] 5.4 Unit tests for both services
- [ ] 5.5 Integration tests: freeze open → 200 + event with monotonic `aggregateSeqNo`; freeze already-frozen replay returns cached response; invalid reason → 422; unfreeze frozen → 200 + event; unfreeze open → 409 `INVALID_STATE_TRANSITION`; freeze on closed → 409 `INVALID_STATE_TRANSITION`; lock-timeout simulation → 503 `RESOURCE_BUSY` with `Retry-After: 1`

## 6. Close

- [ ] 6.1 `closeaccount/` feature package: `CloseAccountService`, `CloseAccountController` (`POST /api/v1/accounts/{id}/close`)
  - Wraps with idempotency guard, uses `findByIdForUpdate`, enforces `balanceMinor == 0` (otherwise `409 NON_ZERO_BALANCE_ON_CLOSE`), transitions to `CLOSED`, sets `closedAt`, emits `account.closed`
- [ ] 6.2 OpenAPI annotations + examples
- [ ] 6.3 Unit tests
- [ ] 6.4 Integration tests: close with zero balance → 200 + event + `closedAt` set; close with non-zero balance → 409; idempotent close replay; reopen attempt (unfreeze on closed) → 409 `INVALID_STATE_TRANSITION`

## 7. PATCH

- [ ] 7.1 `patchaccount/` feature package: `PatchAccountService`, `PatchAccountController` (`PATCH /api/v1/accounts/{id}`) accepting `application/merge-patch+json`
  - Wraps with idempotency guard, uses `findByIdForUpdate`
  - Patchable: `overdraftLimitMinor`, `displayName` only; any other JSON key → `422 UNSUPPORTED_PATCH_FIELDS`
  - `null` = no change; empty `displayName` → `422 INVALID_DISPLAY_NAME`
  - Lowering `overdraftLimitMinor` below `|min(0, balanceMinor)|` → `422 OVERDRAFT_LOWER_THAN_USED`
  - Emits `account.overdraft_limit_changed` and/or `account.display_name_changed` only for actually-changed fields
  - **No-op PATCH** (every field equals current or null): still creates idempotency record, emits no outbox event, returns `200 OK` with unchanged resource
- [ ] 7.2 OpenAPI annotations + examples; document the merge-patch content type; surface the 24-hour idempotency-key contract
- [ ] 7.3 Unit tests covering each patch combination, including unknown-field rejection and no-op behavior
- [ ] 7.4 Integration tests: raise overdraft → event emitted; lower below used → 422; change display name → event emitted; empty display name → 422; PATCH `currency` → 422 `UNSUPPORTED_PATCH_FIELDS`; PATCH `{"foo":"bar"}` → 422 `UNSUPPORTED_PATCH_FIELDS`; no-op PATCH → 200 + idempotency record + zero outbox events; PATCH on closed → 409; idempotent PATCH replay

## 8. Build & verify

- [ ] 8.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 8.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 8.3 `./gradlew :services:account-service:test`
- [ ] 8.4 `./gradlew :services:account-service:buildHealth` clean
- [ ] 8.5 `scripts/lint.sh` clean
- [ ] 8.6 `helm lint services/account-service/deploy/helm/account-service` still passes; the chart's ConfigMap may need entries for `lock_timeout` / `statement_timeout` if not in `application.yml`

## 9. OpenSpec finalization

- [ ] 9.1 `openspec status --change "add-account-management"` reports all artifacts done
- [ ] 9.2 After implementation and merge, run `/opsx:archive add-account-management`
