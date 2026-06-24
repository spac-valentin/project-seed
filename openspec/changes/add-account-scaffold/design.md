## Context

This is the first production module in the seed mono-repo. The scaffold has to be boring on purpose: the only goal is "service runs, Hello answers, Helm deploys." Anything fancy (persistence, message bus, banking logic) belongs to later changes. The conventions (vertical slice, MapStruct, ports/adapters, etc., per [ADR-0002](../../../docs/adr/0002-pragmatic-vertical-slice-architecture.md)) are encoded in the `new-service` skill so the scaffold inherits them automatically without hand-rolled boilerplate.

The Helm chart targets vanilla Kubernetes 1.28+ APIs. The chart is written to work on any conformant local cluster: the developer's choice of local-K8s tool (and how container images are loaded into it) is an operational concern, not a spec concern, so the chart does not name a specific runtime.

## Goals / Non-Goals

**Goals**

- A reproducible scaffold via the `new-service` skill (no hand-rolled boilerplate).
- A trivial endpoint that proves end-to-end HTTP wiring works (controller → serializer → HTTP response).
- A Helm chart simple enough to read in one screen, complete enough to deploy on any conformant local K8s cluster.
- No premature abstractions — no library chart, no umbrella chart (those land when service #2 arrives).

**Non-Goals**

- Persistence layer (no DB, no Flyway).
- Event bus (no Pub/Sub, no Kafka).
- Authentication / authorization (`X-Principal` and friends arrive with `add-account-management`).
- Multi-replica / HA semantics — `replicas: 1` is the default; HPA / PDB are operator concerns.
- Production-grade observability — Spring Boot actuator defaults only.
- TLS / Ingress / Service Mesh — all are deployment-environment concerns, not part of this chart.
- Secret management — no secrets needed in this slice.

## Decisions

### D1. Scaffold via the `new-service` skill

Use the existing project skill rather than hand-rolling. The skill emits the package layout (`ro.vspac.accountservice.{model, port, persistence, messaging, exception, config, <feature>}`), `build.gradle` template, `application.yml`, `AccountServiceApplication.java`, ArchUnit convention test, and `settings.gradle` registration in one step.

**Why.** Consistency across services starts on day one. Conventions baked into the skill don't drift.

### D2. Hello endpoint shape

Path `/api/v1/hello`. Method `GET`. Response `200 OK`, `Content-Type: application/json`, body `{"message":"Hello"}`. No path parameters, query parameters, or request body. Idempotent and side-effect-free.

**Alternatives considered.** (a) `/hello` without versioning — rejected: every production endpoint will live under `/api/v1`, the scaffold should match so version-routing infrastructure (gateway, OpenAPI grouping) is exercised end-to-end from day one. (b) Reuse `/actuator/health` — rejected: actuator exists already; the Hello endpoint proves the application's own controller/serializer wiring works, which actuator alone does not exercise.

### D3. Image build via Jib

Use Jib to build OCI images without a Dockerfile. Default image tag `account-service:latest` (no registry prefix) so a fresh `jibDockerBuild` is immediately consumable by the chart on a local cluster that can resolve images from its local image daemon or a co-located registry. Production deployments override via Gradle properties (`jib.to.image=registry.example.com/account-service:<version>`).

**Why.** Reproducible builds, no Docker daemon required on the dev box, idiomatic Spring Boot deployment, and the default tag is registry-prefix-free so any local-K8s tool can resolve it via its own image-loading mechanism.

### D4. Helm chart location — per-service

The chart lives at `services/account-service/deploy/helm/account-service/`, per ADR-0002 vertical-slice ownership. The chart is versioned with the code, bumped in the same PR as code changes that need a chart edit.

When the second service joins the repo, common templates can be factored into a library chart at `infra/helm/lib/spring-boot-service/` and both services' charts can depend on it. That refactor is **out of scope** for v1 (premature optimization for a one-service repo).

### D5. Helm chart minimum components

Chart.yaml + values.yaml + templates:

- `_helpers.tpl` — name templating, full labels, selector labels.
- `deployment.yaml` — single replica by default, exposes `containerPort: 8080`, `imagePullPolicy: IfNotPresent` so local images aren't re-pulled, liveness and readiness probes against `/actuator/health/liveness` and `/actuator/health/readiness`, mounts the ConfigMap and injects `SPRING_PROFILES_ACTIVE`.
- `service.yaml` — `ClusterIP` on port 8080, name `account-service`.
- `serviceaccount.yaml` — named after the chart, no extra RBAC.
- `configmap.yaml` — carries the active Spring profile.

**Explicitly out**: Ingress, HPA, PDB, NetworkPolicy, Secret. Each is an operator concern that lands when its first need is real.

### D6. Local Kubernetes parity

The chart targets vanilla K8s 1.28+ APIs. Local clusters can pull the `account-service:latest` image provided the image is loaded into the cluster's registry or daemon — each local-K8s tool has its own loading mechanism, captured in the operational README, not in the spec.

### D7. Profiles

`local`, `test`, `prod` profile YAML files are wired but empty (functionally identical to the default). Future changes (`add-account-management` etc.) populate them as they add side-effecting components.

### D8. No persistence

No Flyway, no DB connection pool, no JPA starter. The scaffold runs without a database. Subsequent changes introduce Postgres + Flyway when their capabilities require it.

## Risks / Trade-offs

- **Scaffold is minimal**: production-readiness checks (resource limits, security context, NetworkPolicy) are sparse. *Mitigation*: deferred-list entries in the operational README; subsequent changes layer them on as their requirements emerge.
- **No persistence-aware integration test**: the only integration test in this change hits `/api/v1/hello` against a running `@SpringBootTest` context. Testcontainers integration tests come with the change that introduces persistence.

## Migration Plan

Greenfield. No migration. Subsequent capability changes assume the scaffold is in place.

## Open Questions

- **Liveness/readiness probe paths**: design defaults to `/actuator/health/liveness` and `/actuator/health/readiness`. Confirm during chart authoring; trivial to change if Spring Boot 4.1 defaults differ.
- **Default Java base image**: `eclipse-temurin:25-jre-alpine` is the working assumption. If the team prefers `distroless` or a different vendor, that's a build.gradle one-liner.
