---
description: Conventions for shared/ cross-cutting modules
paths:
  - "shared/**"
---

- `shared/common/` — business-agnostic utilities only. No domain logic. Services depend on it, never the reverse.
- `shared/test-fixtures/` — shared test utilities (builders, fakes, object mothers, Testcontainers helpers). Depend on it with: `testImplementation(testFixtures(project(':shared:test-fixtures')))`.
- A `shared/<name>` directory is invisible to Gradle until it has a `build.gradle` and is registered in `settings.gradle` (`include 'shared:<name>'`).
- `shared/test-fixtures/` may depend on `shared/common/` but not on any service module. `shared/common/` has no dependency on other shared modules.
