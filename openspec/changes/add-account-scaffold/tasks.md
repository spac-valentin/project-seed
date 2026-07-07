> The scaffold is one bite-sized vertical slice: service skeleton + Hello endpoint + Jib image + Helm chart + local-deploy quickstart. Nothing more.

## 0. Skeleton

- [x] 0.1 Run `scripts/new-service.sh account-service` (or invoke the `new-service` skill) to scaffold `account-service/` with `build.gradle`, `application.yml`, `AccountServiceApplication.java`, ArchUnit convention test, `settings.gradle` registration
- [x] 0.2 Confirm package layout matches ADR-0002: `ro.vspac.accountservice.{model, port, persistence, messaging, exception, config, hello}`
- [x] 0.3 Springdoc OpenAPI: confirm `/v3/api-docs` and `/swagger-ui.html` are exposed
- [x] 0.4 Spring profiles `local`, `test`, `prod` with profile-specific YAML files (empty placeholders for future changes)
- [x] 0.5 Update root `AGENTS.md` to register `account-service` in the services list
- [x] 0.6 `hello/` feature package: stub `HelloController` exposing `GET /api/v1/hello`, `HelloResponse(String message)` record

## A. Domain model

No domain model for the scaffold — the Hello endpoint is a pure sanity check.

## B. Persistence & messaging

No persistence or messaging for the scaffold.

## C. Services

No service layer for the scaffold — `HelloController` returns a static response.

## D. Controllers & DTOs

- [x] D.1 `HelloController` returns `{"message":"Hello"}`
- [x] D.2 OpenAPI `@Operation` annotation with summary and example response
- [x] D.3 Unit test for `HelloController` via MockMvc
- [x] D.4 Integration test hitting `/api/v1/hello` against a running `@SpringBootTest` context

## E. Cross-cutting

- [x] E.1 Image build via Jib: confirm plugin version pinned in `settings.gradle` `pluginManagement`
- [x] E.2 Apply plugin in `account-service/build.gradle` via bare `id 'com.google.cloud.tools.jib'` (no version — resolves from `pluginManagement`)
- [x] E.3 Configure default image: `to.image = "account-service:latest"`, `from.image = "eclipse-temurin:25-jre-alpine"`, `container.ports = ["8080"]`
- [x] E.4 Verify locally: `./gradlew :account-service:jibDockerBuild` produces the image
- [x] E.5 Helm chart: `Chart.yaml` (`apiVersion: v2`, `type: application`, `name: account-service`, `version: 0.1.0`)
- [x] E.6 `values.yaml` with: `image.repository`, `image.tag`, `image.pullPolicy`, `replicaCount`, `service.type`, `service.port`, `resources`, `nodeSelector`, `tolerations`, `affinity`, `springProfile`
- [x] E.7 `templates/_helpers.tpl` with `fullname`, `labels`, `selectorLabels` helpers
- [x] E.8 `templates/deployment.yaml` — `replicas: {{ .Values.replicaCount }}` (default 1), `containerPort: 8080`, liveness probe `/actuator/health/liveness`, readiness probe `/actuator/health/readiness`, `imagePullPolicy: IfNotPresent`, env `SPRING_PROFILES_ACTIVE` injected from ConfigMap, resources from values
- [x] E.9 `templates/service.yaml` — `ClusterIP`, port 8080, selector matching `selectorLabels`
- [x] E.10 `templates/serviceaccount.yaml` — named after chart, no special permissions
- [x] E.11 `templates/configmap.yaml` — carries `SPRING_PROFILES_ACTIVE` keyed off `.Values.springProfile` (default `local`)
- [x] E.12 `helm lint helm/account-service` passes; `helm template` renders without errors
- [x] E.13 Verify default render: exactly one Deployment with `replicas: 1`, `containerPort: 8080`, `imagePullPolicy: IfNotPresent`, both probe paths; one ClusterIP Service on port 8080; one ConfigMap with `SPRING_PROFILES_ACTIVE: local`
- [x] E.14 `account-service/README.md` documents the install loop: `jibDockerBuild` → load image → `helm install` → `port-forward` → `curl /api/v1/hello`
- [x] E.15 README documents uninstall (`helm uninstall account-service`) and rolling redeploy (`helm upgrade`)
- [x] E.16 README links to specs and design

## Build & verify

- [ ] V.1 `./gradlew :account-service:spotlessApply`
- [ ] V.2 `./gradlew :account-service:checkstyleMain`
- [ ] V.3 `./gradlew :account-service:test`
- [ ] V.4 `./gradlew checkGradleVersions`
- [ ] V.5 `./gradlew buildHealth` clean (account-service has no unused/misconfigured deps)
- [ ] V.6 `scripts/lint.sh` clean
- [ ] V.7 `./gradlew :account-service:jibDockerBuild` produces a local image
- [ ] V.8 `helm lint helm/account-service`
- [ ] V.9 Manual end-to-end test: install via Helm on a local cluster, `port-forward`, `curl /api/v1/hello` returns `200 {"message":"Hello"}`

## OpenSpec finalization

- [ ] F.1 `openspec status --change "add-account-scaffold"` reports all artifacts done
- [ ] F.2 After implementation and merge, run `/opsx:archive add-account-scaffold` to move the change to `openspec/changes/archive/` and sync deltas into `openspec/specs/`
