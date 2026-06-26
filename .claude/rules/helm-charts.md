---
description: Helm chart layout conventions
paths:
  - "helm/**"
---

- One chart per service, under `helm/<service-name>/` with `Chart.yaml`, `values.yaml`, `templates/`. Add `values-<env>.yaml` files as needed once a chart actually has environment-specific overrides — not required from day one (e.g. `helm/account-service/` doesn't have one; profile selection there is via `--set springProfile=<name>` instead).
- Image builds: use `./gradlew :<service>:jibDockerBuild` for local Docker daemon (development); use `./gradlew :<service>:jib` to push to a registry (CI/deployment). Charts must reference the registry image path in `values.yaml`, not a local image.
- Image tag: set `image.tag: latest` as default in `values.yaml` for local dev. In CI, override with the Git SHA or semantic version via `--set image.tag=<sha>`.
- Validate charts before committing: run `helm lint helm/<service-name>/` and `helm template helm/<service-name>/`.
