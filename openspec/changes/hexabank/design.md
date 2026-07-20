## Context

Hexabank is a greenfield reference implementation on top of the existing project-seed mono-repo. The codebase already has the `account-service` module scaffolded (Gradle subproject, Spring Boot 4.1, ArchUnit convention test, Helm skeleton, Jib image build, and a `/api/v1/hello` smoke-test endpoint). All four hexabank services will follow the same vertical-slice + pure-domain architecture (ADR-0002) already established by the project's conventions.

The implementation targets local development on OrbStack Kubernetes. No CI/CD pipeline changes or cloud environment wiring are in scope for this change.

## Goals / Non-Goals

**Goals:**
- Implement all four services end-to-end: account-service, transfer-service, notification-service, payment-gateway-service
- Showcase hexagonal architecture, transactional outbox, at-least-once Pub/Sub delivery, orchestrated saga, Resilience4j, and pluggable adapters
- Single `helm install` brings up the complete stack on OrbStack
- Each pattern is isolated to the service that best showcases it — no cross-service leakage of concerns

**Non-Goals:**
- Production-grade security (auth, TLS, secrets management)
- Real external payment rail integration (simulated only)
- Real email/SMS sending (FakeMessageSender for local)
- Two-phase debit / card auth-capture (design-aware deferral, noted in `account-management` spec)
- Horizontal scaling or multi-replica deployments

## Decisions

### D1: Account-service as sole balance authority

All balance mutations (debit/credit) go through account-service. Transfer-service never writes to balances directly; it calls account-service via REST. Rationale: prevents split-brain balances; `SELECT FOR UPDATE` pessimistic lock is only needed in one place; idempotency key enforcement is centralized.

Alternative considered: transfer-service owns balances during transfer lifecycle (event-sourced ledger). Rejected — adds event-sourcing complexity that obscures the simpler hexagonal patterns this service is meant to showcase.

### D2: Transactional outbox over CDC

Both transfer-service and payment-gateway-service use the transactional outbox pattern (same-transaction write to `outbox_events` table + Spring Integration poller) rather than Debezium CDC.

Rationale: no additional Kafka/Debezium infrastructure; Spring Integration poller is testable with embedded H2; showcases the pattern with minimal operational dependencies.

ADR-001 documents the outbox-vs-CDC tradeoff formally.

### D3: Orchestrated saga in transfer-service

Transfer-service owns the external transfer state machine. It calls account-service and payment-gateway-service imperatively and handles compensation explicitly. Compensation failure → `REQUIRES_MANUAL_REVIEW` terminal state.

Alternative: choreography via Pub/Sub events. Rejected — harder to trace, state scattered across services, makes the "saga pattern" harder to illustrate cleanly. ADR-003 documents this.

### D4: Resilience4j ordering — Bulkhead → Circuit Breaker → Retry → Timeout

Applied on transfer-service's outbound calls to account-service and payment-gateway-service. Ordering (outermost→innermost): Bulkhead first (limits concurrent calls before any retry amplification), then Circuit Breaker (fail-fast when downstream is unhealthy), then Retry (exponential backoff on transient errors), then Timeout (caps individual attempt duration). ADR-004 documents this.

### D5: Spring profiles for pluggable MessageSender

`profile=local` → `FakeMessageSender` (logs to stdout). `profile=prod` → real SendGrid/Twilio adapters (stub classes only, no real credentials). Same `MessageSender` outbound port; Spring `@Profile` selects the bean. Demonstrates hex arch adapter swapping without test complexity.

### D6: OrbStack K8s over docker-compose

All infra (PostgreSQL x4, Pub/Sub emulator, Prometheus, Grafana) runs as K8s resources in OrbStack's built-in cluster. Rationale: real K8s primitives (Service DNS, StatefulSets, probes, PVCs) give dev/prod parity; single `helm install` is simpler than a large docker-compose file with health-check ordering. ADR-005 documents this.

### D7: Helm umbrella chart

`helm/hexabank/` is the umbrella; each service has a subchart. `values-local.yaml` holds OrbStack-specific overrides (StorageClass `openebs-hostpath`, resource limits, NodePort for Grafana). ADR-006 documents umbrella vs Kustomize.

### D8: Idempotency key strategy

Each mutating operation that can be retried requires an `idempotency_key` column:
- account-service `debit`/`credit` operations: `idempotency_key` on the transaction record
- transfer-service saga steps: `transferId + "debit"`, `transferId + "compensate"` as keys
- payment-gateway-service instruction submission: `idempotencyKey` on instruction record

On duplicate key: return the stored result without re-executing. ADR-002 documents consumer-side deduplication.

### D9: Delivery attempt tracking in notification-service

`Notification` entity holds mutable `status` (PENDING/SENT/FAILED). Each send attempt creates an immutable `DeliveryAttempt`. Retry poller (`@Scheduled`) picks up FAILED notifications with `attemptCount < 3` using exponential backoff timestamps. `AuditEntry` is written once at notification creation — immutable, append-only, separate table.

## Risks / Trade-offs

- **Spring Integration poller granularity** → Outbox polling interval (e.g., 5 s) introduces latency between transfer commit and Pub/Sub publish. Acceptable for a reference impl; real systems use sub-second polling or CDC.
- **Single-node PostgreSQL per service** → No HA, no replication. PVC data survives pod restart but not volume deletion. Acceptable for local dev; prod would need a managed DB.
- **Pub/Sub emulator ordering** → Emulator does not guarantee ordering. Idempotent consumers and state-machine guards in transfer-service handle duplicate/out-of-order events.
- **`REQUIRES_MANUAL_REVIEW` is a terminal state** → No automated recovery path for failed compensation. In a real system, an ops alert + runbook would be needed. Stub alert (log at ERROR level) is sufficient for the reference impl.
- **Resilience4j configuration** → Retry amplification risk if bulkhead is too large. Conservative defaults (bulkhead maxConcurrent=10, retry maxAttempts=3) avoid overwhelming a slow downstream.

## Migration Plan

No migration — greenfield. Deployment sequence for local dev:

1. Build all four service images with `./gradlew jibDockerBuild`
2. `helm install hexabank helm/hexabank/ -f helm/hexabank/values-local.yaml -n hexabank --create-namespace`
3. Verify all pods `Running`: `kubectl get pods -n hexabank`
4. Smoke test: `kubectl port-forward svc/account-service 8080:8080 -n hexabank` → `GET /api/v1/hello`

Rollback: `helm uninstall hexabank -n hexabank`

## Open Questions

- **Pub/Sub topic/subscription naming convention**: `{service}-{event-type}` (e.g., `transfer-service-transfer-events`) vs flat `transfer-events`. Recommendation: flat names match the design doc; easier to read in emulator UI.
- **Grafana dashboard source**: hand-crafted JSON vs Grafonnet vs community dashboard import. Recommendation: import community Spring Boot dashboard + minimal custom panels for saga state counts.
- **Quiet-hours timezone**: notification-service quiet-hours feature — store user TZ in `NotificationPreference` or derive from locale? Recommendation: store `zoneId` string in preference record.
