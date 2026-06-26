---
description: Helm chart layout conventions
paths:
  - "helm/**"
---

- One chart per service, under `helm/<service-name>/` with `Chart.yaml`, `values.yaml`, `templates/`. Add `values-<env>.yaml` files as needed once a chart actually has environment-specific overrides — not required from day one (e.g. `helm/account-service/` doesn't have one; profile selection there is via `--set springProfile=<name>` instead).
- Charts reference images produced by Jib (`./gradlew :<service>:jib`) — no separate Dockerfile-based build.
