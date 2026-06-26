# account-service — deferred work & mental notes

Captured during the `/opsx:explore` session on **2026-06-23**.

These items are intentionally **out of scope for v1** of `account-service`, but each one carries a concrete reason, the design hooks already left in place so we can add it later without a migration, and a rough trigger condition for when to revisit.

The active v1 scope lives in the corresponding OpenSpec change (to be proposed next).

---

## 1. ADR — Cursor pagination for ledger / statement endpoints

**Status:** TODO, write before implementation lands.

**Why an ADR is warranted.** [.claude/rules/controllers.md](../../.claude/rules/controllers.md) says to use Spring's `Pageable` in controllers and repositories. The ledger / statement endpoint deliberately diverges:

- Cursor pagination (opaque cursor encoding the last `seq_no` returned) is required because the ledger grows under the reader's feet. Offset-based pagination on a growing append-only stream produces duplicates and skips for any client reading more than one page.
- The cursor is anchored on the per-account `seq_no` (a per-aggregate monotonic counter), which gives a stable total order independent of `posted_at` clock ties.
- This is a localized exception — list-accounts and other reads keep `Pageable`.

**ADR outline**
- Context: append-only ledger, real-time growth, exactly-once read semantics required for banking statements.
- Decision: cursor pagination, base64-encoded JSON `{seq:<long>}`, applied **only** to ledger/statement endpoints.
- Consequences: small carve-out from the project-wide pagination convention; `Pageable` remains the default everywhere else.
- Alternatives considered: page-number pagination (rejected — instability under writes), keyset-on-`(posted_at,id)` (rejected — uglier, requires composite cursor, ties under nanosecond clock collisions).

Create via `adr-new "Cursor pagination for ledger endpoints"` from inside `nix-shell`.

---

## 2. Two-phase debit (authorize / capture / void)

**Deferred — v2.** Required if and when account-service ever fronts card / POS / 3-D-Secure flows.

**Design hooks left in v1 so this is non-breaking later**
- `ledger_entry.type` is an enum — reserve `AUTH_HOLD`, `CAPTURE`, `VOID` values from day one.
- API response shape for `GET /accounts/{id}` exposes a single `balance` field today, but the JSON key is named to allow a sibling `availableBalance` later: `{ "currentBalance": {...}, "availableBalance": {...} }`. v1: both equal. v2: `availableBalance = currentBalance − Σ(active AUTH_HOLDs)`.
- Outbox event types reserve `account.hold_placed`, `account.hold_captured`, `account.hold_voided`.

**Trigger to revisit.** First downstream that needs hold semantics (card issuer integration, merchant capture).

---

## 3. Dormancy / abandonment / escheatment

**Deferred — regulatory, not technical.** EU directives push dormant balances to the state after ~10y inactivity; US state laws vary widely. Out of scope for a seed service, but designing it in retroactively is painful because:
- Needs `last_customer_activity_at` (distinct from `last_entry_at` — system-generated entries like overdraft interest should not reset dormancy).
- Needs a new lifecycle state `DORMANT` between OPEN and CLOSED with its own permitted ops.
- Needs an audit-grade event `account.escheated` and downstream regulator reporting.

**Cheap thing to do now**
- Add a nullable `last_customer_activity_at` column on `account` and update it in the credit/debit/PATCH paths only (not on interest postings). Costs ~nothing now, saves a backfill later.

**Trigger to revisit.** First regulator inquiry, first jurisdiction expansion, or product PM raising it.

---

## 4. Interest strategy — beyond flat 10% APR

**Deferred — single strategy ships in v1.** v1 wires `FlatRateOverdraftInterestStrategy(0.10)` in `config/`. Future strategies plug into the same `OverdraftInterestStrategy` port.

**Future strategies to anticipate**
- Tiered by customer segment (retail vs SMB vs private banking).
- Variable rate referenced to a central bank base rate (BCE / FED / BNR).
- Promotional rates with start/end dates.
- Per-account rate override (set via PATCH).
- Different day-count conventions per jurisdiction (act/365 vs act/360 vs 30/360).

**Design hooks**
- Strategy bean wired in `config/AccountServiceConfig.java`. Swapping is a one-line bean change.
- `LedgerEntry.type=INTEREST` already in the enum.
- Idempotency key `interest:<acct>:<YYYY-MM>` guarantees monthly job reruns are safe.

**Trigger.** Product asks for variable rate, or first overdraft-pricing complaint.

---

## 5. Joint accounts / multi-owner

**Deferred.** v1 assumes one `customerId` per account. Joint accounts (spouse-and-spouse, business partners) need:
- Account ↔ Customer many-to-many table.
- Per-owner permissions (view, debit, close).
- Multi-signature thresholds for large debits.

**Design hook.** Keep `customerId` on `account` as **primary owner** in v1. Joint owners go into a future `account_owner` table with foreign key to `account` — additive, no schema rewrite.

---

## 6. Account number (external identifier) format

**Deferred — depends on jurisdiction & payment-rail integration.** v1 exposes the internal `UUID` as the account id. No human-readable / payment-rail-compatible number yet (IBAN, BBAN, SWIFT, ACH routing+account).

**Cheap thing to do now**
- Reserve a nullable `external_account_number VARCHAR(34)` column on `account`. Don't populate. Generation strategy (IBAN with country code + check digit, or random N-digit + Mod 97) is a v2 decision.

**Trigger.** First payment-rail integration (SEPA, ACH, FedNow, etc.) or customer-facing UI that needs a human-readable account number.

---

## 7. Multi-tenancy / multi-bank

**Deferred — v1 is single-tenant per user decision (2026-06-23).** If we ever serve multiple banks from one deployment:
- Every row needs `tenant_id` / `bank_id`.
- Every query filters on it.
- Idempotency keys scope to `(tenant, principal, key)`.
- Outbox events carry `tenantId`.

**Design hook.** None for v1 — accept that multi-tenancy is a deliberate, large rework if it ever happens.

---

## 8. GDPR / right-to-erasure on PII fields

**Deferred.** v1 stores `customerId` as opaque reference (no PII) and `displayName` (free-text, PII-adjacent). Erasure mechanics:
- Cannot delete ledger rows.
- Can pseudonymize `displayName` and `actor_id` strings.
- Customer-PII proper lives in customer-service; cascade-on-erasure happens via an event from customer-service.

**Trigger.** First erasure request, or DPO escalation.

---

## 9. Anti-money-laundering / sanctions screening hooks

**Deferred.** No AML / SDN / sanctions screening in v1. Money moves freely subject only to balance, currency, and overdraft rules.

**Design hook.** Outbox events `account.credited` / `account.debited` carry enough to drive a downstream AML service. When AML lands, it becomes a pre-debit hook via a new outbound port `AmlPort` and a sync call before the ledger insert.

---

## 10. Customer service — real integration

**Deferred — v1 uses an always-valid stub.** Per user decision (2026-06-23).

**Design hook**
- `CustomerPort` interface in `port/`, always-valid stub bean in `config/` for v1.
- Real impl plugs in as a new bean (REST client or gRPC) without touching service code.
- Failure modes when the real customer-service is down become a separate ADR (fail-open vs fail-closed for `POST /accounts`).

---

## 11. Closed-account reopen

**Deferred — policy decision.** v1: `CLOSED` is terminal. Reopening = open a new account with a new id.

**Why not allow reopen.** Statement continuity, idempotency-key collision risk, downstream consumer state machines. Almost no real bank reopens closed accounts.

---

## 12. Fraud / velocity limits beyond simple max-amount cap

**Deferred — v1 only has per-op caps.** v2 ideas:
- Daily / weekly / monthly volume per account.
- Velocity rule (N debits within M minutes).
- Geo-risk scoring.

**Design hook.** Same `AmlPort`-style pre-debit hook (see §9). One pre-debit hook covers AML, fraud, and limits.

---

## 13. ETag / If-Match concurrency control on PATCH

**Deferred decision.** v1 PATCH (overdraftLimit, displayName) uses last-write-wins. If product wants stronger concurrency:
- Return `ETag: "<account.version>"` on every `GET /accounts/{id}`.
- Require `If-Match: "<version>"` on PATCH; reject mismatched with `412 Precondition Failed`.

**Trigger.** First admin-tool race condition reported.

---

## 14. Hard delete / retention policy

**Deferred.** v1 never hard-deletes accounts or ledger rows. Long-term retention policy (after how many years post-close is data archived to cold storage?) belongs to ops, not to the service.

**Trigger.** Compliance officer or storage cost.

---

## 15. Backfill / migration of existing accounts

**Not applicable to v1.** Greenfield service. Mentioned here so future-us remembers to write a backfill ADR if account-service ever absorbs accounts from a legacy system.

---

## 16. Operator workflow for non-zero balance on CLOSED accounts

**Deferred — v1 raises the alert, does not resolve.** A reversal posted against an entry on a `CLOSED` account is permitted (correction discovered post-close — design D13) and may leave the account with a non-zero balance. The account stays `CLOSED` (no reopen — design D8). The system emits an `account.closed_with_residual` event so a downstream service can detect the state.

**What v1 does not do.** Settle the residual. Settlement means one of: refund the customer (if positive balance), write off (if small negative), open a recovery case (if material negative), or trigger escheatment (if dormant + jurisdiction requires). All of these belong to an ops / back-office tool that does not exist yet.

**Design hooks left in place**
- `account.closed_with_residual` event in the outbox catalog so a downstream consumer can subscribe from day one.
- `CLOSED` accounts are not reopened (per §11); settlement happens via fresh accounts or non-account-service tooling.
- The ledger remains the audit source of truth — any future settlement entries are normal CREDIT / DEBIT rows posted by an operator-actor principal.

**Trigger to revisit.** First production-grade post-close reversal, or back-office team requesting the residual queue.

---

## 17. X-Principal defense in depth (gateway trust)

**Deferred — v1 trusts the upstream header.** The service reads `X-Principal: <id>` and writes it as `actor_id` on every entry. There is no token validation, no shared-secret check, and no mTLS between gateway and service in v1 (design D15). This is acceptable only while the service is deployed behind a healthy upstream gateway and never directly reachable from the public Internet.

**What v2 should add**
- mTLS between gateway pod and account-service pod.
- A shared-secret header (e.g., `X-Gateway-Auth: <hmac>`) so the service can refuse requests that aren't from the known gateway.
- Network policy (Kubernetes NetworkPolicy / VPC firewall) restricting ingress to the gateway namespace.
- Optional: switch `X-Principal` to a JWT signed by the gateway and validated in the service.

**Why deferred.** Banking microservices typically live behind a trust boundary by infrastructure convention. v1 ships when the convention is enforced operationally; v2 hardens the service so the convention failing is detected at the service level too.

**Trigger to revisit.** Any of: the service ever needs to face the public Internet directly, the first multi-tenant deployment, an audit finding, or a near-miss where the network policy was misconfigured.

---

## Operational mental notes (not deferred features — process)

- **Event schema versioning.** Each event envelope carries `schemaVersion` (start at 1). Bump only on breaking change. Additive fields keep the version.
- **Outbox poller cadence.** Start with 200ms polling interval; revisit under load.
- **Reconciliation drift threshold.** Job alerts at any non-zero drift in v1 (banking ≠ approximate). Lower noise tolerance possible later if false positives appear.
- **Day-count convention.** v1 uses act/365 for overdraft interest. Document explicitly in the spec to avoid jurisdiction surprises later.
- **Timezone for "day" boundaries.** UTC everywhere, including the monthly interest job. Document in spec.
