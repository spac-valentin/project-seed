---
description: Conventions for shared/ cross-cutting modules
globs:
  - "shared/**"
alwaysApply: false
---

Source: [shared/README.md](../../shared/README.md), [AGENTS.md § Adding a shared utility](../../AGENTS.md#adding-a-shared-utility)

- `shared/common/` — business-agnostic utilities only. No domain logic. Services depend on it, never the reverse.
- `shared/test-fixtures/` — shared test utilities (builders, fakes, object mothers, Testcontainers helpers), pulled in via the `testFixtures` configuration.
- A `shared/<name>` directory is invisible to Gradle until it has a `build.gradle` and is registered in `settings.gradle` (`include 'shared:<name>'`).
