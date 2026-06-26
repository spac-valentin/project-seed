## Context

This change is small in scope — one endpoint, one query method, two value types — but it pins decisions every later change depends on: the `Money` representation (integer math in domain, decimal wire), the immutable-currency invariant, and the `AccountResponse` shape.

## Goals / Non-Goals

**Goals**
- A reliable `GET /api/v1/accounts/{id}` returning the canonical account resource.
- The `Money` value object: integer math everywhere, no `BigDecimal` precision drift inside the service.
- A response shape stable across all future endpoints (open, freeze, etc. return the same resource).

**Non-Goals**
- Mutations of any kind (deferred).
- Concurrency control on reads (read-committed is fine; there's nothing to lock).

## Decisions

### D1. Response shape — `AccountResponse`

`{id, customerId, currency, displayName, status, balance: Money, overdraftLimitMinor, openedAt, closedAt (nullable), version}`. The `balance` field uses the `Money` wire shape `{"amount":"0.00","currency":"EUR"}`; the `overdraftLimitMinor` field stays as a raw `long` because it's already a minor-unit count tied to the account's `currency`. Future changes (open, freeze, credit) MUST return the same shape so client deserializers don't need branching.

### D2. Money representation

- **Domain**: `record Money(long minorUnits, Currency currency)`. Integer math via `plus`, `minus`, `negate`, `isNegative`, `isZero`, `compareTo`.
- **Wire**: `{"amount": "0.00", "currency": "EUR"}`. Decimal scale MUST equal `currency.getDefaultFractionDigits()`; mismatch on deserialization is `INVALID_AMOUNT` (this matters for later mutation endpoints, but the validation lives on the mapper from this change forward).
- **DB**: `BIGINT balance_minor` (already declared in [add-list-accounts](../add-list-accounts/) D1).

**Alternatives considered.** (a) `BigDecimal` in domain — rejected: precision and rounding pitfalls in arithmetic-heavy paths. (b) Integer minor units on the wire — rejected: bad ergonomics for ops and humans reading logs.

### D3. Immutable currency

The account's `currency` is set at open and immutable for the account's lifetime. This change can't be violated yet (no mutation endpoints exist), but the requirement is stated here because GET exposes the field and every later change must respect it.

### D4. Not-found semantics

Unknown id returns `404 Not Found` as an RFC 9457 Problem Details response with `type=https://api.project-seed.dev/problems/account-not-found` (per [.claude/rules/controllers.md](../../../.claude/rules/controllers.md)), via `AccountNotFoundException` mapped by `GlobalExceptionHandler`.

## Risks / Trade-offs

- **Response shape is locked early**: every later mutation endpoint returns this shape. *Mitigation*: explicit; if the shape needs additional fields later (e.g. `availableBalance` for two-phase debit), they are additive — old clients still parse the response.

## Migration Plan

No schema changes.
