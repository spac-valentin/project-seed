## ADDED Requirements

### Requirement: Reversal operation

The system SHALL expose `POST /api/v1/accounts/{id}/reversal` accepting `{originalEntryId, reason}`. The endpoint requires `Idempotency-Key` and `X-Principal`. On success it MUST insert a new ledger row of `type=REVERSAL` with `signedAmountMinor = -original.signedAmountMinor`, `correlationId = original.id`, update the cached balance, and enqueue an `account.reversed` event — all in one database transaction.

The endpoint MUST be idempotent on `Idempotency-Key`. `correlationId` MUST be UNIQUE across rows where `type=REVERSAL`, preventing a second reversal of the same original. Reversing a `REVERSAL` MUST be rejected at the application layer with `type=https://api.project-seed.dev/problems/already-reversed`. If two distinct reversal requests (different `Idempotency-Key` values) target the same `originalEntryId`, the second insert MUST fail the `UNIQUE (correlation_id) WHERE type=REVERSAL` constraint; the application MUST map the resulting database error to `409 Conflict` with `type=https://api.project-seed.dev/problems/already-reversed` — the same code as the application-layer guard.

A reversal that would push `balanceAfterMinor` below `-overdraftLimitMinor` MUST still succeed (corrections win over limits) and MUST additionally enqueue an `account.reversal_overdraft_breach` warning event in the same transaction.

When the original entry's account is in `CLOSED` status, the reversal MUST still succeed; the account MUST remain in `CLOSED` status (no transition, no reopen) regardless of the resulting balance. If the resulting `balanceAfterMinor` is non-zero, the system MUST additionally enqueue an `account.closed_with_residual` event so an operator workflow can settle the residual. Operator settlement of the residual is out of v1 scope.

If a single reversal triggers multiple events (e.g. on a closed account with overdraft breach AND residual), the events MUST have distinct, strictly increasing `aggregateSeqNo` values in the order: `account.reversed`, `account.reversal_overdraft_breach` (if applicable), `account.closed_with_residual` (if applicable).

#### Scenario: Reversal of a credit

- **WHEN** the client posts a reversal of a `CREDIT` entry whose `signedAmountMinor=5000`
- **THEN** a new `REVERSAL` row is inserted with `signedAmountMinor=-5000` and `correlationId` equal to the original entry's id; the cached balance decreases by `5000`; `account.reversed` is enqueued

#### Scenario: Reversal of a debit

- **WHEN** the client posts a reversal of a `DEBIT` entry whose `signedAmountMinor=-5000`
- **THEN** a new `REVERSAL` row is inserted with `signedAmountMinor=+5000`; the cached balance increases by `5000`; `account.reversed` is enqueued

#### Scenario: Double reversal via DB unique constraint

- **WHEN** the client posts two reversals of the same `originalEntryId` with different `Idempotency-Key` values
- **THEN** the second insert fails the `UNIQUE(correlation_id) WHERE type=REVERSAL` constraint and the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/already-reversed`

#### Scenario: Double reversal via idempotency replay

- **WHEN** the client posts two reversals of the same `originalEntryId` with the same `Idempotency-Key`
- **THEN** the second returns the cached `200 OK` response; only one REVERSAL row exists

#### Scenario: Reversal of a reversal rejected

- **WHEN** the client posts a reversal whose `originalEntryId` points to a row whose `type=REVERSAL`
- **THEN** the system returns `409 Conflict` with `type=https://api.project-seed.dev/problems/already-reversed`

#### Scenario: Reversal breaches overdraft

- **WHEN** reversing a credit would drop the cached balance below `-overdraftLimitMinor`
- **THEN** the reversal still succeeds, `account.reversed` is enqueued, and an additional `account.reversal_overdraft_breach` warning event is enqueued with the next consecutive `aggregateSeqNo`

#### Scenario: Reversal on closed account with zero residual

- **WHEN** the client reverses an entry on a `CLOSED` account such that the resulting balance is `0`
- **THEN** the reversal succeeds; only `account.reversed` is enqueued; no `account.closed_with_residual` event

#### Scenario: Reversal on closed account with non-zero residual

- **WHEN** the client reverses an entry on a `CLOSED` account such that the resulting balance is non-zero
- **THEN** the reversal succeeds; the account stays `CLOSED`; both `account.reversed` and `account.closed_with_residual` are enqueued with consecutive `aggregateSeqNo`

#### Scenario: Original entry not found

- **WHEN** the client posts a reversal with an `originalEntryId` that does not exist or belongs to a different account
- **THEN** the system returns `404 Not Found` with `type=https://api.project-seed.dev/problems/ledger-entry-not-found`
