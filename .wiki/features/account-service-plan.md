---
title: "account-service Build Plan"
type: "feature"
status: "active"
source_paths:
  - "openspec/changes/add-account-scaffold/"
  - "openspec/changes/add-list-accounts/"
  - "openspec/changes/add-get-account/"
  - "openspec/changes/add-open-account/"
  - "openspec/changes/add-freeze-unfreeze/"
  - "openspec/changes/add-close-account/"
  - "openspec/changes/add-patch-account/"
  - "openspec/changes/add-credit-account/"
  - "openspec/changes/add-debit-account/"
  - "openspec/changes/add-reverse-entry/"
  - "openspec/changes/add-list-entries/"
  - "openspec/changes/add-overdraft-interest/"
  - "openspec/changes/add-reconciliation/"
  - "openspec/config.yaml"
---

# account-service Build Plan

**Status: change #1 (`add-account-scaffold`) is implemented** — `account-service/` exists at the repo root
with a working `GET /api/v1/hello` endpoint and a Helm chart, verified end-to-end on a local cluster. See
[[account-service-hello-endpoint]]. Changes #2–13 below are still planning-only. Everything is an OpenSpec
change under [openspec/changes/](../../openspec/changes/), each its own `.openspec.yaml` + `proposal.md` +
`design.md` + `tasks.md` + `specs/<capability>/spec.md`. The domain rationale was originally written as one
large proposal ([openspec/changes/_superseded/add-account-service/](../../openspec/changes/_superseded/add-account-service/),
see [[banking-ledger-design]]) and then split per the repo's "make the change easy, then make the easy change"
rule in [openspec/config.yaml](../../openspec/config.yaml): infra prerequisites ship as their own change before
the feature that needs them, and each change must independently deliver one observable thing.

## Sequencing (each depends on the previous landing first)

1. **add-account-scaffold** (implemented) — the prerequisite every later change builds on: `account-service/`
   module via the [new-service skill](repo-scaffolding.md) (root-level, not under a `services/` directory —
   the proposal's draft path was corrected during implementation), one endpoint (`GET /api/v1/hello`), Jib
   image, Helm chart at `helm/account-service/` (`Deployment`/`Service`/`ServiceAccount`/`ConfigMap`, no
   Ingress/HPA/PDB/Secret). No DB, no Pub/Sub. Verified: `helm install` + `curl /api/v1/hello` returns
   `200 {"message":"Hello"}` on a local OrbStack cluster. See [[account-service-hello-endpoint]] and
   [[scaffold-tooling-fixes]] for the shared-tooling bugs this first implementation surfaced.
2. **add-list-accounts** — first real endpoint, `GET /api/v1/accounts` (`Pageable`, filters). Drags in Postgres,
   Flyway, the `account` table (with columns later changes will need, to avoid migration churn), JPA repository,
   `AccountPersistencePort`, RFC 9457 error handling, `GlobalExceptionHandler`.
3. **add-get-account** — `GET /api/v1/accounts/{id}`. Introduces `Money`/`Currency` value objects and the
   account resource shape every later endpoint reuses.
4. **add-open-account** — `POST /api/v1/accounts`, the first mutating endpoint. Heaviest single change: lights up
   idempotency, transactional outbox, Pub/Sub publisher, pessimistic locking, and the `X-Principal` actor model
   that every later mutation reuses.
5. **add-freeze-unfreeze** — `POST .../freeze` / `.../unfreeze`, paired since they're one toggle. Lifecycle
   bookkeeping only — the "freeze blocks debits" rule doesn't activate until credit/debit land.
6. **add-close-account** — `POST .../close`, terminal `OPEN|FROZEN → CLOSED`. Enforces
   `balance_minor==0` from day one even though it's vacuous until the ledger exists.
7. **add-patch-account** — `PATCH /api/v1/accounts/{id}` (RFC 7396 merge-patch), scoped to `overdraftLimitMinor`
   and `displayName` only; unknown keys rejected.
8. **add-credit-account** — `POST .../credit`, the first money operation. Drags in the entire ledger capability:
   append-only `ledger_entry`, `seq_no`, the CHECK-constraint carve-outs.
9. **add-debit-account** — `POST .../debit`, symmetric to credit; activates the freeze-blocks-debit rule and the
   overdraft cap.
10. **add-reverse-entry** — `POST .../reversal`, the third money verb; unlocks the CHECK carve-outs and the
    `account.reversal_overdraft_breach` / `account.closed_with_residual` events.
11. **add-list-entries** — `GET .../entries`, the statement endpoint; the one place that uses cursor pagination
    instead of `Pageable`.
12. **add-overdraft-interest** — `OverdraftInterestStrategy` port + flat-rate v1 impl + monthly scheduled job.
13. **add-reconciliation** — nightly read-only sum/chain check job; the last operational safety net.

See [[banking-ledger-design]] for the cross-cutting domain decisions (idempotency, outbox, ledger sequencing,
overdraft interest, reconciliation) and [[account-service-deferred]] for what's explicitly out of v1 scope.

## Process

Changes are authored/advanced via the `opsx:*` skills (`explore` → `propose` → `apply` → `sync-specs` →
`archive`), see [[openspec-workflow]]. Local end-to-end verification of each change uses the
[deploy-local skill](repo-scaffolding.md) against an OrbStack Kubernetes cluster.
