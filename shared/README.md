# shared/

Cross-cutting modules shared across services. Two conventions live here:

| Directory | Purpose |
|-----------|---------|
| [common/](common/) | Business-agnostic utilities. No domain logic. Services depend on it; never the reverse. |
| [test-fixtures/](test-fixtures/) | Shared test utilities — builders, fakes, object mothers, Testcontainers helpers. Pulled in via `testFixtures` configuration. |

Until either directory has a `build.gradle`, it is **not** registered in `settings.gradle` and is invisible to Gradle. Add the first concrete module by:

1. Creating `shared/<name>/build.gradle`.
2. Appending `include 'shared:<name>'` to `settings.gradle`.

See [AGENTS.md § Adding a shared utility](../AGENTS.md#adding-a-shared-utility) for the rules.
