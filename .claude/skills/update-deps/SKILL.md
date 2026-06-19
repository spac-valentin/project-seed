---
name: update-deps
description: >
  Update and format the project's dependency version catalog by running Gradle's
  versionCatalogUpdate task. Produces a report of which
  dependencies changed (old version -> new version) and flags anything the user should
  know about (major version bumps, potential breaking changes). Use this skill when the
  user says things like "update dependencies", "update deps", "upgrade libraries",
  "check for dependency updates", "update version catalog", "update versions", or
  invokes /update-deps.
---

# Update Dependencies

Updates `gradle/libs.versions.toml` using the `versionCatalogUpdate` Gradle task, then reports what changed.

## Steps

1. Run the update:
   ```bash
   ./gradlew versionCatalogUpdate 2>&1
   ```

2. Diff the changes using git:
   ```bash
   git diff gradle/libs.versions.toml
   ```

3. If there were changes, regenerate the root lock files:
   ```bash
   ./gradlew dependencies --write-locks 2>&1
   ```
   Then, **for each subproject** registered in `settings.gradle` (`include '<name>'` lines), regenerate that subproject's lock file:
   ```bash
   ./gradlew :<subproject>:dependencies --write-locks 2>&1
   ```
   If `settings.gradle` lists no `include` entries (this happens on a fresh seed before any service has been scaffolded), skip this step — there are no subprojects to lock.

4. Present a report to the user with:
   - A table of updated dependencies: library name, old version, new version
   - Flag any **major version bumps** (e.g. 2.x -> 3.x) — these are likely breaking and the user should review changelogs
   - Flag any **Spring Boot or framework upgrades** — these often require migration steps
   - If nothing changed, just say everything is up to date

## Report format

Use a markdown table:

| Dependency | Old | New | Notes |
|---|---|---|---|
| lombok | 1.18.30 | 1.18.34 | patch |
| mockito | 5.11.0 | 6.0.0 | **major bump** — check changelog |

If there are no updates, say: "All dependencies are already up to date."
