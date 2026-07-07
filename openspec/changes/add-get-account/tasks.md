## 0. Skeleton

- [ ] 0.1 Add value object `Money(long minorUnits, Currency currency)` in `model/` — fields and constructor only, arithmetic methods as `// TODO: implement in Layer A`
- [ ] 0.2 Add `Currency` value type wrapping an ISO-4217 code — static factory stub
- [ ] 0.3 `getaccount/` feature package: stub `GetAccountService`, stub `GetAccountController` (`GET /api/v1/accounts/{id}`), `AccountResponse` record, `AccountMapper` interface
- [ ] 0.4 `AccountNotFoundException` class (extends `AccountServiceException`; body deferred)
- [ ] 0.5 Wire `GetAccountService` bean in config

## A. Domain model

- [ ] A.1 Implement `Money` arithmetic: `plus`, `minus`, `negate`, `isNegative`, `isZero`, `compareTo`
- [ ] A.2 Implement `Currency` static factory using `java.util.Currency.getInstance(code)`; reject unknown codes
- [ ] A.3 Add `MoneyDto` ↔ `Money` MapStruct mapper that validates decimal scale against `currency.getDefaultFractionDigits()` and rejects mismatches with `INVALID_AMOUNT`
- [ ] A.4 Flesh out `AccountNotFoundException` mapping to `404 ACCOUNT_NOT_FOUND` in `GlobalExceptionHandler`
- [ ] A.5 Unit tests for `Money` arithmetic (incl. `negate`, sign tests, `plus`/`minus` precision), `Currency` factory (unknown code rejected), and `MoneyDto` mapper round-trip + scale validation

## B. Persistence & messaging

- [ ] B.1 Extend `AccountPersistencePort` with `findById(AccountId): Optional<Account>`
- [ ] B.2 JPA repository implements `findById`

## C. Services

- [ ] C.1 Implement `GetAccountService`: call `findById`, throw `AccountNotFoundException` if empty
- [ ] C.2 Unit tests for `GetAccountService` with mocked port (returns Optional)

## D. Controllers & DTOs

- [ ] D.1 Finalize `GetAccountController`, `AccountResponse`, and `AccountMapper`
- [ ] D.2 `@Operation` annotation with summary, request example, success example, 404 example
- [ ] D.3 Integration tests with Testcontainers + seeded account: get existing → 200 + correct shape; get unknown id → 404 `ACCOUNT_NOT_FOUND`; balance field renders as `{"amount":"0.00","currency":"EUR"}` with the right scale

## Build & verify

- [ ] V.1 `./gradlew :services:account-service:spotlessApply`
- [ ] V.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] V.3 `./gradlew :services:account-service:test`
- [ ] V.4 `scripts/lint.sh` clean
- [ ] V.5 `helm lint services/account-service/deploy/helm/account-service` still passes
- [ ] V.6 Manual: seed an account, `curl /api/v1/accounts/{id}` returns the shape from design D1

## OpenSpec finalization

- [ ] F.1 `openspec status --change "add-get-account"` reports all artifacts done
- [ ] F.2 After implementation and merge, run `/opsx:archive add-get-account`
