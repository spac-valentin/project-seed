# GitHub Actions

CI workflows for project-seed.

This directory is intentionally empty in the seed. When a service is added, create at minimum:

| Workflow | Trigger | Purpose |
|----------|---------|---------|
| `ci.yml` | push, pull_request | `./gradlew check buildHealth` + `scripts/lint.sh` |
| `release.yml` | tag push | `./gradlew :<service>:jib` to publish images |

Each new service that ships an image needs to be added to `release.yml`. The base CI workflow handles all modules automatically via the Gradle multi-project build.
