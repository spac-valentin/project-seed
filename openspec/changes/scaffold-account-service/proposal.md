## Why

`account-service` does not exist yet; this change lays the runnable skeleton — module, Helm chart, and a smoke-test endpoint — so every subsequent banking-account feature has a stable, deployable base to build on.

## What Changes

- New Gradle module `account-service` registered in `settings.gradle`
- Spring Boot application entry-point (`AccountServiceApplication.java`)
- `GET /api/v1/hello` controller returning fixed JSON `{"message":"hello"}` with `200 OK`
- Minimal Helm chart (Deployment + Service + ConfigMap) targeting the local OrbStack cluster
- ArchUnit convention test wired to the new module

## Capabilities

### New Capabilities

- `hello-endpoint`: Smoke-test HTTP endpoint that proves the service boots, serves JSON, and is reachable through the Helm-deployed Service.

### Modified Capabilities

*(none)*

## Impact

- **New module**: `account-service/` — no existing modules affected
- **Build**: `settings.gradle` gains one `include` line; root `build.gradle` shared config applies automatically
- **Helm**: new chart under `helm/account-service/`
- **Depends on**: none — this is the root prerequisite for all future account-service changes
