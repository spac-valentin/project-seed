> The scaffold is one bite-sized vertical slice: service skeleton + Hello endpoint + Jib image + Helm chart + local-deploy quickstart. Nothing more.

## 1. Service skeleton

- [ ] 1.1 Run `scripts/new-service.sh account-service` (or invoke the `new-service` skill) to scaffold `services/account-service/` with `build.gradle`, `application.yml`, `AccountServiceApplication.java`, ArchUnit convention test, `settings.gradle` registration
- [ ] 1.2 Confirm package layout matches ADR-0002: `ro.vspac.accountservice.{model, port, persistence, messaging, exception, config, hello}`
- [ ] 1.3 Springdoc OpenAPI: confirm `/v3/api-docs` and `/swagger-ui.html` are exposed
- [ ] 1.4 Spring profiles `local`, `test`, `prod` with profile-specific YAML files (empty placeholders for future changes)
- [ ] 1.5 Update root `AGENTS.md` to register `account-service` in the services list

## 2. Hello endpoint

- [ ] 2.1 `hello/` feature package: `HelloController` exposing `GET /api/v1/hello`
- [ ] 2.2 Response record `HelloResponse(String message)` returning `{"message":"Hello"}`
- [ ] 2.3 OpenAPI `@Operation` annotation with summary and example response
- [ ] 2.4 Unit test for `HelloController` via MockMvc
- [ ] 2.5 Integration test hitting `/api/v1/hello` against a running `@SpringBootTest` context

## 3. Image build via Jib

- [ ] 3.1 Add Jib plugin alias to `gradle/libs.versions.toml` (`jib-gradle-plugin`)
- [ ] 3.2 Apply plugin in `services/account-service/build.gradle` via `libs.<alias>` (never raw coordinates)
- [ ] 3.3 Configure default image: `to.image = "account-service:latest"`, `from.image = "eclipse-temurin:25-jre-alpine"`, `container.ports = ["8080"]`
- [ ] 3.4 Verify locally: `./gradlew :services:account-service:jibDockerBuild` produces the image; `docker images | grep account-service` confirms

## 4. Helm chart

- [ ] 4.1 Create `services/account-service/deploy/helm/account-service/Chart.yaml` (`apiVersion: v2`, `type: application`, `name: account-service`, `version: 0.1.0`, `appVersion` matching project version)
- [ ] 4.2 Create `values.yaml` with: `image.repository`, `image.tag`, `image.pullPolicy`, `replicaCount`, `service.type`, `service.port`, `resources`, `nodeSelector`, `tolerations`, `affinity`, `springProfile`
- [ ] 4.3 `templates/_helpers.tpl` with `fullname`, `labels`, `selectorLabels` helpers
- [ ] 4.4 `templates/deployment.yaml` — `replicas: {{ .Values.replicaCount }}` (default 1), `containerPort: 8080`, liveness probe `/actuator/health/liveness`, readiness probe `/actuator/health/readiness`, `imagePullPolicy: IfNotPresent`, env `SPRING_PROFILES_ACTIVE` injected from ConfigMap, resources from values
- [ ] 4.5 `templates/service.yaml` — `ClusterIP`, port 8080, selector matching `selectorLabels`
- [ ] 4.6 `templates/serviceaccount.yaml` — named after chart, no special permissions
- [ ] 4.7 `templates/configmap.yaml` — carries `SPRING_PROFILES_ACTIVE` keyed off `.Values.springProfile` (default `local`)
- [ ] 4.8 `helm lint services/account-service/deploy/helm/account-service` passes
- [ ] 4.9 `helm template services/account-service/deploy/helm/account-service` renders without errors
- [ ] 4.10 Verify default render: exactly one Deployment with `replicas: 1`, `containerPort: 8080`, `imagePullPolicy: IfNotPresent`, both probe paths; one ClusterIP Service on port 8080; one ConfigMap with `SPRING_PROFILES_ACTIVE: local`

## 5. Local deployment quickstart

- [ ] 5.1 `services/account-service/README.md` documents the install loop: `jibDockerBuild` → load image into the local cluster (per the cluster's mechanism) → `helm install account-service ./deploy/helm/account-service` → `kubectl port-forward svc/account-service 8080:8080` → `curl http://localhost:8080/api/v1/hello`
- [ ] 5.2 README documents uninstall (`helm uninstall account-service`) and rolling redeploy (`helm upgrade`)
- [ ] 5.3 README links to specs and design

## 6. Build & verify

- [ ] 6.1 `./gradlew :services:account-service:spotlessApply`
- [ ] 6.2 `./gradlew :services:account-service:checkstyleMain`
- [ ] 6.3 `./gradlew :services:account-service:test`
- [ ] 6.4 `./gradlew checkGradleVersions`
- [ ] 6.5 `./gradlew :services:account-service:buildHealth` clean
- [ ] 6.6 `scripts/lint.sh` clean
- [ ] 6.7 `./gradlew :services:account-service:jibDockerBuild` produces a local image
- [ ] 6.8 `helm lint services/account-service/deploy/helm/account-service`
- [ ] 6.9 Manual end-to-end test: install via Helm on a local cluster, `port-forward`, `curl /api/v1/hello` returns `200 {"message":"Hello"}`

## 7. OpenSpec finalization

- [ ] 7.1 `openspec status --change "add-account-scaffold"` reports all artifacts done
- [ ] 7.2 After implementation and merge, run `/opsx:archive add-account-scaffold` to move the change to `openspec/changes/archive/` and sync deltas into `openspec/specs/`
