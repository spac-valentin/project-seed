## 1. Value types

- [ ] 1.1 Add value object `Money(long minorUnits, Currency currency)` in `model/` with `plus`, `minus`, `negate`, `isNegative`, `isZero`, `compareTo`
- [ ] 1.2 Add `Currency` value type wrapping an ISO-4217 code; static factory uses `java.util.Currency.getInstance(code)` and rejects unknown codes
- [ ] 1.3 Add `MoneyDto` ↔ `Money` MapStruct mapper that validates decimal scale against `currency.getDefaultFractionDigits()` and rejects mismatches with `INVALID_AMOUNT`
- [ ] 1.4 Unit tests for `Money` arithmetic (incl. `negate`, sign tests, `plus`/`minus` precision), `Currency` factory (unknown code rejected), and `MoneyDto` mapper round-trip + scale validation

## 2. Persistence + service

- [ ] 2.1 Extend `AccountPersistencePort` with `findById(AccountId): Optional<Account>`
- [ ] 2.2 JPA repository implements `findById`
- [ ] 2.3 Add `AccountNotFoundException` (extends `AccountServiceException`); maps to `404 ACCOUNT_NOT_FOUND` in `GlobalExceptionHandler`
- [ ] 2.4 `getaccount/` feature package: `GetAccountService`, `GetAccountController` (`GET /api/v1/accounts/{id}`), `AccountResponse` DTO, MapStruct mapper from `Account` to `AccountResponse`

## 3. Tests

- [ ] 3.1 Unit tests for `GetAccountService` with mocked port (returns Optional)
- [ ] 3.2 Integration tests with Testcontainers + seeded account: get existing → 200 + correct shape; get unknown id → 404 `ACCOUNT_NOT_FOUND`; balance field renders as `{"amount":"0.00","currency":"EUR"}` with the right scale

## 4. OpenAPI

- [ ] 4.1 `@Operation` annotation with summary, request example, success example, 404 example

## 5. Build & verify

- [ ] 5.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 5.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 5.3 `./gradlew :services:account-service:test`
- [ ] 5.4 `scripts/lint.sh` clean
- [ ] 5.5 `helm lint services/account-service/deploy/helm/account-service` still passes
- [ ] 5.6 Manual: seed an account, `curl /api/v1/accounts/{id}` returns the shape from design D1

## 6. OpenSpec finalization

- [ ] 6.1 `openspec status --change "add-get-account"` reports all artifacts done
- [ ] 6.2 After implementation and merge, run `/opsx:archive add-get-account`
