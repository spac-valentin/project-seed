---
title: "account-service: Deferred Scope & Triggers"
type: "note"
status: "active"
source_paths:
  - "openspec/notes/account-service-deferred.md"
updated_at: "2026-06-26"
---

# account-service — Deferred Work & Mental Notes

Full detail lives in
[openspec/notes/account-service-deferred.md](../../../../Library/Application%20Support/JetBrains/IntelliJIdea2026.1/scratches/account-service-deferred.md), captured during
an `/opsx:explore` session on 2026-06-23. This page indexes the items and their revisit triggers; see
[[banking-ledger-design]] for how the v1 design leaves hooks for each.

| # | Deferred item | Trigger to revisit |
|---|---|---|
| 1 | ADR: cursor pagination for ledger endpoints (not yet written) | Before `add-list-entries` implementation lands |
| 2 | Two-phase debit (authorize/capture/void) | First card/POS/3-D-Secure integration |
| 3 | Dormancy / abandonment / escheatment | First regulator inquiry or jurisdiction expansion |
| 4 | Overdraft interest beyond flat 10% APR | Product asks for variable rate / pricing complaint |
| 5 | Joint accounts / multi-owner | — (design hook: keep `customerId` as primary owner, add `account_owner` table later) |
| 6 | External account number (IBAN/BBAN/SWIFT) | First payment-rail integration or customer-facing UI |
| 7 | Multi-tenancy / multi-bank | Deliberate large rework if it ever happens |
| 8 | GDPR right-to-erasure | First erasure request or DPO escalation |
| 9 | AML / sanctions / fraud velocity hooks | When `AmlPort` pre-debit hook is needed |
| 10 | Real `CustomerPort` integration (v1 is an always-valid stub) | When customer-service is ready to integrate |
| 11 | Closed-account reopen | Not planned — policy decision, not a technical gap |
| 12 | Fraud/velocity limits beyond per-op cap | Same `AmlPort`-style hook as #9 |
| 13 | ETag/If-Match concurrency on PATCH | First admin-tool race condition reported |
| 14 | Hard delete / retention policy | Compliance officer or storage cost pressure |
| 15 | Backfill/migration of legacy accounts | N/A — greenfield service |
| 16 | Operator settlement workflow for `account.closed_with_residual` | First production-grade post-close reversal |
| 17 | `X-Principal` defense in depth (mTLS, shared secret, NetworkPolicy) | Service ever faces the public Internet, or an audit finding |

## Operational notes (process, not deferred features)

- Event envelope carries `schemaVersion` starting at 1; bump only on breaking change.
- Outbox poller starts at 200ms; revisit under load.
- Reconciliation alerts on *any* non-zero drift in v1 (banking ≠ approximate).
- Day-count convention for overdraft interest is act/365 — documented explicitly to avoid jurisdiction surprises.
- All "day" boundaries (including the monthly interest job) are UTC.
