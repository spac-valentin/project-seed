## Context

This change introduces the account aggregate — the entity that customers can open, get, list, freeze, unfreeze, close, and PATCH. It is the foundation that [add-ledger](../add-ledger/) layers money operations onto. No money movement happens here; this change is about the account row, its lifecycle, the metadata endpoints, and the concurrency model that every later mutation will rely on.

Authentication and customer integration are deliberately stubbed in v1 — the upstream gateway asserts `X-Principal`, and a `CustomerPort` returns "valid" until a real customer-service exists.

## Goals / Non-Goals

**Goals**

- A single account aggregate with a tight, well-bounded lifecycle.
- Pessimistic per-account locking that subsequent money-movement endpoints reuse.
- Strict currency invariant (single, immutable per account).
- Lifecycle event emission via the outbox contract from [add-outbox-events](../add-outbox-events/).
- Idempotent mutations everywhere (open, freeze, unfreeze, close, PATCH).

**Non-Goals**

- Authentication / authorization (delegated to upstream gateway).
- Customer ownership and KYC (stub port, real integration deferred).
- Joint accounts / multi-owner permissions (deferred).
- External account-number formats (IBAN, BBAN — deferred).
- ETag / If-Match concurrency on PATCH (deferred; last-write-wins for v1).

## Decisions

### D1. Storage model — `account` row with cached balance

A single `account` row owns: `id`, `customer_id`, `currency`, `display_name`, `status`, `balance_minor` (cached projection of the ledger; maintained by [add-ledger](../add-ledger/)), `overdraft_limit_minor`, `next_event_seq` (per-account event sequence used by [add-outbox-events](../add-outbox-events/)), `opened_at`, `closed_at`, `version`.

No `CHECK` constraint on `balance_minor` (the column tracks whatever the ledger says after the most recent entry, including REVERSAL/INTEREST rows that may legitimately push past the overdraft limit; the constraint lives on `ledger_entry` with a carve-out instead — see [add-ledger](../add-ledger/) D3).

### D2. Concurrency — pessimistic `SELECT … FOR UPDATE` on the account row

Every mutating operation (open's first ledger insert if any, freeze, unfreeze, close, PATCH, and the money operations introduced by [add-ledger](../add-ledger/)) opens its database transaction by locking the target `account` row. Inside the locked section it bumps `next_event_seq` (returns the assigned `aggregate_seq_no` for the outbox row), reads/writes domain state, inserts ledger and outbox rows as applicable, updates the cached balance, and commits.

`lock_timeout = 5s` configured per connection; on timeout the system returns `503 Service Unavailable` with `code=RESOURCE_BUSY` and a `Retry-After: 1` header.

**Alternatives considered.** (a) Optimistic locking with `@Version` — rejected: retry-on-conflict noise on hot accounts and complicates idempotency interactions. (b) Serializable isolation — rejected: unpredictable serialization-failure rate under contention.

**Why.** Money is the canonical case for pessimistic locking: correctness over throughput, contention is bounded per account, and the critical section is short.

### D3. Currency model — single currency per account, immutable

Account currency is set at open and validated against `java.util.Currency.getInstance(code)` at the controller boundary. Cross-currency transfers are not in scope for v1. No endpoint can change `currency` after open.

### D4. Money representation

- Domain type: `record Money(long minorUnits, Currency currency)`. Integer math everywhere — no `BigDecimal` precision drift inside the service.
- DB columns: `BIGINT amount_minor`, `BIGINT balance_minor`, etc.
- Wire format: `{ "amount": "100.00", "currency": "EUR" }`. The decimal scale must equal `currency.getDefaultFractionDigits()`; mismatch is `INVALID_AMOUNT`.

### D5. Lifecycle — `OPEN ⇄ FROZEN`, `OPEN → CLOSED`, `FROZEN → CLOSED`

- `FROZEN` permits credits (when [add-ledger](../add-ledger/) lands), blocks debits with `ACCOUNT_FROZEN`.
- `CLOSED` is terminal; permits no further entries except a reversal that corrects an error discovered post-close (per [add-ledger](../add-ledger/) D13). A post-close reversal may leave a non-zero balance; the account stays `CLOSED`, no reopen.
- Close requires `balance_minor == 0`; otherwise `NON_ZERO_BALANCE_ON_CLOSE`.
- Freeze/unfreeze require a `reason` from the enum `{SUSPECTED_FRAUD, COURT_ORDER, KYC_INCOMPLETE, OPERATIONAL, OTHER}`.

**Alternatives considered.** Allow reopen of `CLOSED` — rejected (statement continuity, idempotency-key collision, downstream state-machine pain). Drop `FROZEN` — rejected (operationally essential).

### D6. PATCH scope — `overdraftLimit`, `displayName` only

JSON Merge Patch (RFC 7396) shape. Status transitions go through dedicated `/freeze`, `/unfreeze`, `/close` endpoints — never through PATCH. `null` on a patch field means "no change"; an empty `displayName` is rejected as `INVALID_DISPLAY_NAME`. Lowering `overdraftLimit` below the currently used overdraft (i.e., new limit < `|min(0, balance_minor)|`) is rejected as `OVERDRAFT_LOWER_THAN_USED`. Unknown JSON keys (anything other than `overdraftLimitMinor` and `displayName`) rejected as `UNSUPPORTED_PATCH_FIELDS` — RFC 7396's "ignore unknown" is intentionally overridden in favor of strict banking conservatism. A PATCH that does not change any field still creates an idempotency record (so retries return the cached response) but emits no outbox event.

### D7. Limits — service-level per-operation caps

Configurable `account-service.limits.max-single-credit-minor` and `max-single-debit-minor` (default: 1,000,000 EUR-equivalent each). Rejection code: `OVER_LIMIT`. Fat-finger / trivial-abuse guards until a dedicated anti-fraud service exists. These don't apply to PATCH or lifecycle endpoints; they target money flows introduced by [add-ledger](../add-ledger/).

### D8. Auth / actor — trust upstream `X-Principal`

The service does not authenticate. It reads `X-Principal: <id>` from every mutating request and stores it as `actor_id` on outbox events (and on ledger entries once [add-ledger](../add-ledger/) lands). Behind a trusted gateway in production; documented contract.

### D9. Customer — stub port, always-valid

`CustomerPort.validate(customerId): boolean` always returns `true` in v1. Bean in `config/`. Real integration plugs in by swapping the bean.

### D10. List pagination — `Pageable`

`GET /api/v1/accounts` uses Spring `Pageable` per [CODING.md § Pagination](../../../docs/conventions/CODING.md#pagination). Default sort `openedAt DESC`. Default page size 50. Maximum page size 200 (values above clamped). Cursor pagination is a carve-out only for ledger endpoints, justified by an ADR in [add-ledger](../add-ledger/).

### D11. Database tuning baseline

- `lock_timeout = 5s` per connection — caps `SELECT FOR UPDATE` waits.
- `statement_timeout = 10s` — caps runaway queries.
- HikariCP defaults (pool size 10) for v1.
- Indexes: `INDEX(customer_id)` on `account`.

### D12. Observability

Account id is intentionally **not** a metric label (high cardinality). It is a span attribute via Micrometer Tracing for per-request investigation. Mutation counters per endpoint are introduced by the changes that ship the mutations ([add-ledger](../add-ledger/)).

## Risks / Trade-offs

- **Pessimistic locking on hot accounts** → throughput cap per account. *Mitigation*: short critical section, `lock_timeout = 5s` returns `RESOURCE_BUSY` rather than blocking forever, treasury/fee accounts can be split later.
- **Trusting `X-Principal`** assumes a healthy upstream gateway. *Mitigation*: documented contract; runbook states the service must never face the public Internet directly. Defense-in-depth deferred — see [notes/account-service-deferred.md §17](../../notes/account-service-deferred.md).
- **Single currency per account** simplifies v1 but blocks multi-currency wallets. *Mitigation*: explicit non-goal; deferred.

## Migration Plan

Greenfield. New Flyway migration creates `account`. No data to migrate.
