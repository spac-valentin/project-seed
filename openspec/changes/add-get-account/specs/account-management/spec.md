## ADDED Requirements

### Requirement: Get an account

The system SHALL expose `GET /api/v1/accounts/{id}` returning the current account resource including `id`, `customerId`, `currency`, `displayName`, `status`, `balance` (as a `Money` value: `{"amount":"<decimal>","currency":"<ISO>"}`), `overdraftLimitMinor`, `openedAt`, `closedAt` (nullable), and `version`. Unknown id MUST return `404 Not Found` as an RFC 9457 Problem Details response (per [.claude/rules/controllers.md](../../../../../.claude/rules/controllers.md)) with `type=https://api.project-seed.dev/problems/account-not-found`.

#### Scenario: Account exists

- **WHEN** the client requests `GET /api/v1/accounts/{id}` for an existing account
- **THEN** the system returns `200 OK` with the account resource, where `balance` renders as `{"amount":"<value>","currency":"<currency>"}` with decimal scale equal to `currency.getDefaultFractionDigits()`

#### Scenario: Account does not exist

- **WHEN** the client requests `GET /api/v1/accounts/{id}` for an unknown id
- **THEN** the system returns `404 Not Found` with `Content-Type: application/problem+json` and body `{"type":"https://api.project-seed.dev/problems/account-not-found", ...}`

### Requirement: Account currency is immutable

The system MUST treat an account's `currency` as set-once and immutable for the lifetime of the account. No endpoint MAY change it. The invariant holds even though no mutation endpoints exist yet — every later change that introduces a mutation MUST respect it.

#### Scenario: GET reflects the stored currency

- **WHEN** the client requests `GET /api/v1/accounts/{id}` after the account was created with `currency=EUR`
- **THEN** the response `currency` field is `EUR`
