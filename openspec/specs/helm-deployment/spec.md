# helm-deployment Specification

## Purpose
TBD - created by archiving change add-account-scaffold. Update Purpose after archive.
## Requirements
### Requirement: Helm chart layout

A Helm chart SHALL exist at `helm/account-service/` containing at minimum `Chart.yaml`, `values.yaml`, and the templates `_helpers.tpl`, `deployment.yaml`, `service.yaml`, `serviceaccount.yaml`, `configmap.yaml`. `Chart.yaml` MUST declare `apiVersion: v2`, `type: application`, `name: account-service`, `version: 0.1.0`, and `appVersion` matching the service's project version.

#### Scenario: Chart files present

- **WHEN** the chart directory is listed
- **THEN** it contains `Chart.yaml`, `values.yaml`, `templates/_helpers.tpl`, `templates/deployment.yaml`, `templates/service.yaml`, `templates/serviceaccount.yaml`, `templates/configmap.yaml`

#### Scenario: Chart lints clean

- **WHEN** `helm lint helm/account-service` runs
- **THEN** it exits with status `0` and reports no errors or warnings

### Requirement: Deployment renders with sensible defaults

The chart MUST render a valid `Deployment` manifest using `helm template` with no value overrides. The rendered Deployment MUST: declare `replicas: 1`, target a container exposing `containerPort: 8080`, set `imagePullPolicy: IfNotPresent` (so locally-built images are not re-pulled), and include `livenessProbe` and `readinessProbe` against `/actuator/health/liveness` and `/actuator/health/readiness` respectively.

#### Scenario: Default render

- **WHEN** `helm template helm/account-service` runs with no `--set` flags
- **THEN** the rendered output contains exactly one `Deployment` with `replicas: 1`, a container with `containerPort: 8080`, `imagePullPolicy: IfNotPresent`, a `livenessProbe.httpGet.path = /actuator/health/liveness`, and a `readinessProbe.httpGet.path = /actuator/health/readiness`

#### Scenario: Replica count override

- **WHEN** the chart renders with `--set replicaCount=3`
- **THEN** the Deployment has `replicas: 3`

### Requirement: Service exposes the app

The chart MUST render a `Service` manifest of type `ClusterIP` exposing port `8080`, selecting the Deployment's pods via the chart's `selectorLabels` helper.

#### Scenario: Service render

- **WHEN** the chart is rendered with defaults
- **THEN** the output contains exactly one `Service` of type `ClusterIP`, port `8080`, with a `selector` matching the Deployment's pod labels

### Requirement: Image reference is configurable

The chart MUST allow image repository and tag overrides via `--set image.repository=...` and `--set image.tag=...`. The default values MUST resolve to `account-service:latest` so a fresh `jibDockerBuild` artifact is usable without overrides.

#### Scenario: Default image

- **WHEN** the chart renders with defaults
- **THEN** the Deployment's container image is `account-service:latest`

#### Scenario: Override image

- **WHEN** the chart renders with `--set image.repository=registry.example.com/account-service --set image.tag=v0.2.0`
- **THEN** the Deployment's container image is `registry.example.com/account-service:v0.2.0`

### Requirement: Spring profile configurable via ConfigMap

The chart MUST render a `ConfigMap` carrying the active Spring profile, and the `Deployment` MUST inject `SPRING_PROFILES_ACTIVE` from that ConfigMap. The default profile MUST be `local`; overrides are via `--set springProfile=<name>`.

#### Scenario: Default profile

- **WHEN** the chart renders with defaults
- **THEN** the ConfigMap contains a key resolving to `SPRING_PROFILES_ACTIVE: local`, and the Deployment's container `env` references it via `valueFrom.configMapKeyRef`

#### Scenario: Override profile

- **WHEN** the chart renders with `--set springProfile=prod`
- **THEN** the ConfigMap entry resolves to `SPRING_PROFILES_ACTIVE: prod`

### Requirement: ServiceAccount provisioned

The chart MUST render a `ServiceAccount` named after the chart (per the `fullname` helper) for the Deployment's pods to run as. No extra RBAC bindings are required in v1.

#### Scenario: ServiceAccount render

- **WHEN** the chart renders with defaults
- **THEN** the output contains exactly one `ServiceAccount` whose name matches the chart's `fullname` helper, and the Deployment's `spec.template.spec.serviceAccountName` references it

