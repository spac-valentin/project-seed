## Why

The `project-seed` mono-repo has no production service yet. Before any banking logic can land, we need a deployable runtime — a Spring Boot service that comes up in Kubernetes and responds to a sanity-check request. This change establishes the shippable shell that every subsequent change (`add-idempotency`, `add-outbox-events`, `add-account-management`, `add-ledger`, `add-overdraft-interest`, `add-reconciliation`) builds on top of.

The scope is deliberately tiny: skeleton + one endpoint + Helm chart. No DB, no message bus, no business logic. The change ships when an operator can `helm install` the chart on a local cluster and `curl /api/v1/hello` returns a greeting.

## What Changes

- New Spring Boot 4.1 / Java 25 microservice module `services/account-service/`, scaffolded via the `new-service` skill, following the vertical-slice + pure-domain conventions defined in [ADR-0002](../../../docs/adr/0002-pragmatic-vertical-slice-architecture.md).
- Single endpoint `GET /api/v1/hello` returning `200 OK` with body `{"message":"Hello"}`. OpenAPI auto-published.
- Jib build configured to produce a container image consumable by local Kubernetes registries — default image tag `account-service:latest` so a fresh `jibDockerBuild` is immediately usable by the chart.
- Helm chart at `services/account-service/deploy/helm/account-service/` with `Chart.yaml`, `values.yaml`, and templates for `Deployment`, `Service`, `ServiceAccount`, `ConfigMap`, and helpers. Targets vanilla K8s 1.28+ APIs; no Ingress, no HPA, no PDB, no Secret in this slice.
- Local-deployment runbook in the service README: build the image, install the chart, port-forward, hit the endpoint.
- ArchUnit + Checkstyle + Spotless wired through the new-service skill's defaults.
- New entry in `gradle/libs.versions.toml`: Jib Gradle plugin (if not already aliased).

## Capabilities

### New Capabilities

- `hello-endpoint`: A `GET /api/v1/hello` endpoint returning a fixed JSON greeting and `200 OK`. Sole purpose: prove the service is running and serving HTTP end-to-end (controller wiring, JSON serialization, Spring Boot startup).
- `helm-deployment`: A Helm chart that renders working K8s manifests (`Deployment` + `Service` + `ServiceAccount` + `ConfigMap`) so an operator can `helm install account-service ./services/account-service/deploy/helm/account-service` and have the service answer requests inside the cluster.

### Modified Capabilities

<!-- None — the openspec/specs directory is empty; this is the first capability set in the repo. -->

## Impact

- **New module**: `services/account-service/` (Spring Boot application) wired into `settings.gradle`.
- **No DB, no Pub/Sub, no persistence** — explicitly out of scope; persistence-aware changes (`add-idempotency`, `add-outbox-events`, `add-account-management`, `add-ledger`) introduce Flyway + Postgres when their capabilities require it.
- **New libraries** added to `gradle/libs.versions.toml`: Jib Gradle plugin (alias `jib-gradle-plugin`) — other dependencies arrive with later changes.
- **No impact** on existing modules (`shared/common`, `shared/test-fixtures`) — neither is consumed in this slice.
- **Future changes** (`add-idempotency`, `add-outbox-events`, `add-account-management`, `add-ledger`, `add-overdraft-interest`, `add-reconciliation`) all plug into the runtime this change establishes; their Helm-chart additions extend the per-service chart introduced here.
