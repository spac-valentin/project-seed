---
description: Helm chart layout conventions
paths:
  - "helm/**"
---

- One chart per service, under `helm/<service-name>/` with `Chart.yaml`, `values.yaml`, `values-<env>.yaml`, `templates/`.
- Charts reference images produced by Jib (`./gradlew :<service>:jib`) — no separate Dockerfile-based build.
