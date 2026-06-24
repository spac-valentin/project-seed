## Why

After [add-list-accounts](../add-list-accounts/), an operator can list accounts but cannot fetch one by id. This change adds `GET /api/v1/accounts/{id}` — the natural complement that completes the read surface for individual accounts. It also introduces the `Money` / `Currency` value types and the resource-shape decisions that every later change (open, freeze, credit, etc.) will return.

## What Changes

- New REST endpoint `GET /api/v1/accounts/{id}` returning the full account resource.
- Response shape: `{id, customerId, currency, displayName, status, balance: Money, overdraftLimitMinor, openedAt, closedAt, version}`. The `balance` field uses the wire shape `{"amount":"0.00","currency":"EUR"}`.
- New domain value object `Money(long minorUnits, Currency currency)` in `model/` with integer math (`plus`, `minus`, `negate`, `isNegative`, `isZero`, `compareTo`).
- New `Currency` value type wrapping ISO-4217, validated via `java.util.Currency.getInstance(code)`.
- New `MoneyDto` ↔ `Money` MapStruct mapper validating decimal scale against `currency.getDefaultFractionDigits()`.
- New `AccountPersistencePort.findById(AccountId)`.
- New exception `AccountNotFoundException` → 404 `ACCOUNT_NOT_FOUND`.

## Capabilities

### Modified Capabilities

- `account-management`: adds Get-by-id requirement and the immutable-currency invariant requirement.

## Impact

- **Depends on** [add-list-accounts](../add-list-accounts/) (`AccountPersistencePort`, `AccountJpaEntity`, persistence wiring) and [add-account-scaffold](../add-account-scaffold/) (runtime + chart).
- **No DB migration** — the columns this change exposes already exist on the `account` table from [add-list-accounts](../add-list-accounts/) D1.
- **No mutations** — no idempotency, no outbox, no events.
- Tests use seeded data via Testcontainers until [add-open-account](../add-open-account/) lights up `POST /api/v1/accounts`.
