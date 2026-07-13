## Context

No `account-service` module exists. Future changes (open-account, list-accounts, freeze/unfreeze, debit/credit) all need a live, Helm-deployable Spring Boot service to build on. This change creates that base without bundling any domain logic.

## Goals / Non-Goals

**Goals:**
- Runnable Spring Boot module registered in the Gradle build
- `GET /api/v1/hello` controller returning fixed JSON — proves HTTP + JSON serialization work
- Minimal Helm chart (Deployment + Service + ConfigMap) that deploys to the local OrbStack cluster
- ArchUnit convention test wired up so future architecture rule violations fail fast

**Non-Goals:**
- Persistence, database schema, Flyway migrations
- Domain model (`Account`, `AccountId`, etc.)
- Any business logic
- Production Ingress, HPA, or PodDisruptionBudget (deferred to a hardening change)
- Authentication / authorization
- Event publishing / Pub/Sub wiring

## Decisions

### Module layout follows ADR-0002 vertical-slice layout

Package root: `ro.vspac.accountservice`. Single `hello/` feature package with `HelloController.java`. No `model/`, `port/`, or `persistence/` packages yet — they appear only when the first real domain feature lands.

*Alternative considered*: flat `controller/` package at root. Rejected — inconsistent with the vertical-slice convention; harder to refactor later.

### Hello endpoint is a plain `@RestController`, no service layer

No `HelloService` between controller and response. The endpoint returns a static value; a service class would be ceremony with no behaviour.

*Alternative considered*: stub service + port interface to pre-wire the pattern. Rejected — YAGNI for a smoke-test endpoint; adds dead code to the skeleton.

### Helm chart uses a ConfigMap for `application.yml` overrides

Port (`8080`), actuator port (`8081`), and log level are externalised via ConfigMap. Secrets (DB passwords, service accounts) are out of scope at this stage.

### No database at this stage

This unblocks skeleton → hello-endpoint in one PR. Persistence arrives in a dedicated prerequisite change before the first banking-account feature.

## Risks / Trade-offs

- **Helm chart not tested in CI** → Mitigation: developer runs `helm lint` and `helm template` locally; OrbStack deploy verified manually as part of this change's acceptance.
- **Skeleton produces no business value directly** → Accepted: its value is the unblocked surface for the next change. Proposal names this explicitly.

## Unblocks

- `add-open-account-endpoint` — needs a live service with persistence wired in (next prerequisite chain step)
