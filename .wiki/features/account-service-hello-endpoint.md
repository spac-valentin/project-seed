---
title: "account-service: Hello Endpoint & Helm Chart"
type: "feature"
status: "active"
source_paths:
  - "account-service/"
  - "helm/account-service/"
  - "openspec/changes/add-account-scaffold/"
updated_at: "2026-06-26"
---

# account-service: Hello Endpoint & Helm Chart

The first implemented slice of `account-service` — change #1 (`add-account-scaffold`) in the
[[account-service-plan]]. Deliberately tiny: skeleton + one endpoint + Jib image + Helm chart, no DB, no
Pub/Sub, no business logic. Generated via [[repo-scaffolding|scripts/new-service.sh]], then hand-extended with
the `hello/` feature package.

## Layout

`account-service/` at the **repo root** (not under `services/` — see [[scaffold-tooling-fixes]] for why the
OpenSpec proposal originally said otherwise):

```
account-service/
├── src/main/java/ro/vspac/accountservice/
│   ├── AccountServiceApplication.java
│   ├── hello/
│   │   ├── HelloController.java   # GET /api/v1/hello, @RestController, default component scan
│   │   └── HelloResponse.java     # record HelloResponse(String message)
│   └── {model,port,persistence,messaging,exception,config}/   # empty, .gitkeep only
├── src/main/resources/application.yml + application-{local,test,prod}.yml (empty placeholders)
├── src/test/java/.../hello/HelloControllerTest.java        # MockMvc standalone setup, no Spring context
├── src/test/java/.../integration/HelloEndpointIntegrationTest.java   # @SpringBootTest + RestTestClient
└── src/test/java/.../architecture/ConventionArchTest.java   # see [[build-quality-tooling]]
```

`GET /api/v1/hello` → `200 OK`, `{"message":"Hello"}`, documented via `@Operation`/`@ApiResponse` at
`/v3/api-docs` and `/swagger-ui.html` (springdoc, auto-wired by the scaffold).

Note: Spring Framework 7 (Spring Boot 4.1) removed `TestRestTemplate` — the integration test uses
`RestTestClient.bindToServer()` instead (`org.springframework.test.web.servlet.client.RestTestClient`).

## Helm chart — `helm/account-service/`

One chart per service at the repo root, per [helm/README.md](../../helm/README.md):

- `Chart.yaml` — `apiVersion: v2`, `name: account-service`, `version: 0.1.0`.
- `values.yaml` — `image.{repository,tag,pullPolicy}`, `replicaCount` (default 1), `service.{type,port}`
  (`ClusterIP`/8080), `springProfile` (default `local`), `resources`, `nodeSelector`/`tolerations`/`affinity`.
- `templates/_helpers.tpl` — `fullname`/`labels`/`selectorLabels`, the standard `helm create`-style helpers.
- `templates/deployment.yaml` — 1 replica, `containerPort: 8080` (fixed), `imagePullPolicy: IfNotPresent`,
  liveness/readiness probes on `/actuator/health/{liveness,readiness}`, `SPRING_PROFILES_ACTIVE` injected from
  the ConfigMap.
- `templates/service.yaml`, `templates/serviceaccount.yaml`, `templates/configmap.yaml`.

No Ingress/HPA/PDB/NetworkPolicy/Secret in v1 — each lands when its first real need shows up. No
`values-<env>.yaml` either, despite [helm-charts.md](../../.claude/rules/helm-charts.md) listing one as part
of the standard layout — env selection in v1 is via `--set springProfile=<name>`, not separate value files.

Verified: `helm lint`, `helm template` (default render + `--set replicaCount=3` /
`--set image.repository=... --set image.tag=...` / `--set springProfile=prod` overrides), and a real
`helm install` → `kubectl port-forward` → `curl http://localhost:8080/api/v1/hello` round trip on OrbStack's
local Kubernetes (`200 {"message":"Hello"}`).

## Image build

Jib (`com.google.cloud.tools.jib`, no Dockerfile): `from.image = eclipse-temurin:25-jre-alpine`,
`to.image = account-service:latest`, `container.ports = ["8080"]`. See [[build-quality-tooling]] for the
Gradle-configuration-cache caveat this surfaced.

## What changed in shared tooling to get here

Being the first real service exercised a lot of previously-untested shared config — see
[[scaffold-tooling-fixes]] for the full list (ArchUnit template, Checkstyle config, `buildHealth` setup,
`controllers.md` wording, path conventions). A retro distilling all of this lives at
[docs/retros/2026-06-26-add-account-scaffold.md](../../docs/retros/2026-06-26-add-account-scaffold.md)
(not yet committed at last wiki ingest — re-check directly if you need it).
