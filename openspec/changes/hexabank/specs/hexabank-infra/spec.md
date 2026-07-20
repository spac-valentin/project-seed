## ADDED Requirements

### Requirement: Helm umbrella chart deploys full stack in one command
The repository SHALL contain a Helm umbrella chart at `helm/hexabank/` with subcharts for each service and infrastructure component. A single `helm install hexabank helm/hexabank/ -f helm/hexabank/values-local.yaml -n hexabank --create-namespace` SHALL bring up the complete hexabank stack on OrbStack Kubernetes.

#### Scenario: Full stack up after single install
- **WHEN** the operator runs `helm install hexabank helm/hexabank/ -f helm/hexabank/values-local.yaml -n hexabank --create-namespace`
- **THEN** all pods in the `hexabank` namespace SHALL reach `Running` or `Ready` status within 3 minutes
- **THEN** `kubectl get pods -n hexabank` SHALL show: account-service, transfer-service, notification-service, payment-gateway-service, postgres-account, postgres-transfer, postgres-notification, postgres-gateway, pubsub-emulator, prometheus, grafana

#### Scenario: Rollback with single uninstall
- **WHEN** the operator runs `helm uninstall hexabank -n hexabank`
- **THEN** all K8s resources in the `hexabank` namespace SHALL be removed

### Requirement: One PostgreSQL StatefulSet per service
The Helm chart SHALL deploy four separate PostgreSQL StatefulSets (one per service) in the `hexabank` namespace, each with its own PersistentVolumeClaim using the `openebs-hostpath` StorageClass. Each database SHALL be reachable only from its owning service pod via K8s Service DNS.

#### Scenario: Databases are isolated
- **WHEN** the stack is running
- **THEN** account-service SHALL connect to `postgres-account.hexabank.svc.cluster.local:5432`
- **THEN** transfer-service SHALL connect to `postgres-transfer.hexabank.svc.cluster.local:5432`
- **THEN** notification-service SHALL connect to `postgres-notification.hexabank.svc.cluster.local:5432`
- **THEN** payment-gateway-service SHALL connect to `postgres-gateway.hexabank.svc.cluster.local:5432`

#### Scenario: Data survives pod restart
- **WHEN** a PostgreSQL pod is deleted and rescheduled
- **THEN** the PVC SHALL retain all data and the pod SHALL reconnect to the existing volume

### Requirement: Pub/Sub emulator provides topics and subscriptions
The Helm chart SHALL deploy a Google Cloud Pub/Sub emulator (`google/cloud-sdk`) in the `hexabank` namespace. The emulator startup script SHALL create topics `transfer-events` and `payment-events` and their corresponding subscriptions (`transfer-events-sub`, `payment-events-sub`).

#### Scenario: Topics exist after startup
- **WHEN** the pubsub-emulator pod reaches `Running`
- **THEN** topics `transfer-events` and `payment-events` SHALL exist in the emulator
- **THEN** subscriptions `transfer-events-sub` and `payment-events-sub` SHALL exist

#### Scenario: Services connect via emulator env vars
- **WHEN** the stack is running
- **THEN** all four services SHALL have `SPRING_CLOUD_GCP_PUBSUB_EMULATOR_HOST=pubsub-emulator.hexabank.svc.cluster.local:8085` injected via ConfigMap

### Requirement: Prometheus scrapes all four services
The Helm chart SHALL deploy a Prometheus instance configured to scrape the `/actuator/prometheus` endpoint of all four services at 15-second intervals.

#### Scenario: Metrics available in Prometheus
- **WHEN** the stack is running and services have handled at least one request
- **THEN** Prometheus SHALL have metrics from all four services (e.g. `http_server_requests_seconds_count` with `service` label)

#### Scenario: Prometheus ConfigMap holds scrape config
- **WHEN** the operator inspects the `prometheus-config` ConfigMap
- **THEN** it SHALL contain scrape jobs for each service pod with the correct port and path

### Requirement: Grafana provides preconfigured dashboards
The Helm chart SHALL deploy Grafana accessible via NodePort. Grafana SHALL be preconfigured with a Prometheus data source and at minimum: (1) a Spring Boot JVM dashboard (imported from Grafana community, ID 4701 or equivalent) and (2) a hexabank overview dashboard showing saga state counts (`COMPLETED`, `COMPENSATED`, `REQUIRES_MANUAL_REVIEW`) and notification delivery rates.

#### Scenario: Grafana accessible on NodePort
- **WHEN** the stack is running
- **THEN** `http://localhost:<nodePort>` SHALL serve the Grafana login page (default admin/admin)

#### Scenario: Prometheus data source connected
- **WHEN** an operator opens Grafana → Data Sources
- **THEN** the Prometheus data source SHALL show `Connected` status pointing to `http://prometheus.hexabank.svc.cluster.local:9090`

#### Scenario: Hexabank overview dashboard shows saga counts
- **WHEN** the hexabank overview dashboard is opened
- **THEN** it SHALL display saga state counts sourced from a `transfer_saga_state_total` Micrometer counter (or equivalent metric)

### Requirement: Services use K8s DNS for inter-service communication
All inter-service HTTP calls SHALL use K8s DNS hostnames of the form `http://<service-name>.hexabank.svc.cluster.local:<port>`. Host addresses SHALL be externalised via Spring `@ConfigurationProperties` backed by environment variables injected from ConfigMaps.

#### Scenario: account-service URL is injected via ConfigMap
- **WHEN** transfer-service starts
- **THEN** the `ACCOUNT_SERVICE_BASE_URL` environment variable SHALL equal `http://account-service.hexabank.svc.cluster.local:8080`

#### Scenario: payment-gateway-service URL is injected via ConfigMap
- **WHEN** transfer-service starts
- **THEN** the `PAYMENT_GATEWAY_BASE_URL` environment variable SHALL equal `http://payment-gateway-service.hexabank.svc.cluster.local:8080`

### Requirement: Liveness and readiness probes on all services
Each service Deployment in the Helm chart SHALL configure liveness and readiness probes hitting `/actuator/health/liveness` and `/actuator/health/readiness` respectively.

#### Scenario: Probe configuration present
- **WHEN** the operator runs `kubectl describe deployment account-service -n hexabank`
- **THEN** both `livenessProbe` and `readinessProbe` SHALL be configured on the container with `httpGet.path` set to the correct actuator endpoint

#### Scenario: Pod not marked Ready until app is healthy
- **WHEN** a service pod starts
- **THEN** it SHALL not receive traffic until the readiness probe returns `200 OK`
