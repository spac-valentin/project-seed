## MODIFIED Requirements

### Requirement: Open an account

The system SHALL expose `POST /api/v1/accounts` that creates a new account in status `OPEN` with a server-assigned UUID identifier. The request body MUST include `customerId` (string) and `currency` (ISO-4217 code) and MAY include `displayName`, `overdraftLimitMinor` (non-negative integer, default `0`), and `openingDeposit` (a `Money` value). The endpoint requires `Idempotency-Key` and `X-Principal` headers. The response status MUST be `201 Created` and the body MUST be the created `AccountResponse`.

The system MUST emit `account.opened` to the outbox in the same transaction as the account row insert, with `aggregateSeqNo=1`.

When `openingDeposit` is **present**:

- The deposit's `currency` MUST equal the request's `currency`; otherwise `422 CURRENCY_MISMATCH`.
- The deposit's amount MUST be strictly positive and decimal-scale-correct; otherwise `422 INVALID_AMOUNT`.
- The deposit's amount MUST NOT exceed `account-service.limits.max-single-credit-minor`; otherwise `422 OVER_LIMIT`.
- The same database transaction MUST insert a `CREDIT` ledger entry with `seqNo=1`, `effectiveOverdraftLimitMinor` copied from the new account, and `idempotencyKey` equal to the open request's `Idempotency-Key` (so a replay of the open never produces a second credit).
- The same transaction MUST enqueue BOTH `account.opened` (`aggregateSeqNo=1`) AND `account.credited` (`aggregateSeqNo=2`) outbox events.

When `openingDeposit` is **absent**, only `account.opened` is emitted; no ledger row is inserted.

The `OPENING_DEPOSIT_NOT_YET_SUPPORTED` stub rejection from `add-open-account` is lifted by this change.

#### Scenario: Open without deposit emits only opened

- **WHEN** the request omits `openingDeposit`
- **THEN** the outbox contains exactly one event: `account.opened` with `aggregateSeqNo=1`; no ledger row exists

#### Scenario: Open with opening deposit posts a ledger CREDIT and emits both events

- **WHEN** the request includes `openingDeposit = {"amount":"100.00","currency":"EUR"}` and `Idempotency-Key: <K>` against a `EUR` account spec
- **THEN** the system inserts a `CREDIT` ledger entry with `seqNo=1`, `signedAmountMinor=10000`, `balanceAfterMinor=10000`, and `idempotencyKey=<K>` in the same database transaction as the account row; the outbox contains an `account.opened` event with `aggregateSeqNo=1` and an `account.credited` event with `aggregateSeqNo=2`

#### Scenario: Opening deposit currency mismatch

- **WHEN** the request has `"currency":"EUR"` and `"openingDeposit":{"amount":"100.00","currency":"USD"}`
- **THEN** the system returns `422 Unprocessable Entity` with `type=https://api.project-seed.dev/problems/currency-mismatch` and creates no account and no ledger row

#### Scenario: Open replay with deposit

- **WHEN** the client replays the same open body with the same `Idempotency-Key` after a successful first call
- **THEN** the cached `201` response is returned; the database still contains exactly one account, one ledger row, one `account.opened` event, and one `account.credited` event
