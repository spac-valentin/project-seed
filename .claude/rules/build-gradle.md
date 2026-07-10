---
description: Gradle build file and dependency version catalog rules
paths:
  - "**/build.gradle"
  - "**/libs.versions.toml"
---

- **Never hardcode a version in `build.gradle`** — no `group:artifact:version` strings, no `version "1.2.3"` blocks, no `toolVersion = "1.2.3"`. Blocked by `./gradlew checkGradleVersions` (run by `scripts/lint.sh`).
- **The single exemption: Gradle plugin versions.** They are pinned in the root `settings.gradle` `pluginManagement { plugins { ... } }` block and ONLY there — the catalog deliberately has no `[plugins]` section, so the two sources can never disagree. Adding a plugin = add its `id ... version ...` line to `pluginManagement`, then apply it by bare `id` in the relevant `build.gradle`.
- Static-analysis tool versions (Checkstyle, PMD, SpotBugs, JaCoCo) live in the catalog `[versions]` table and are referenced from `build.gradle` as `libs.versions.<name>.get()`.
- Add the alias to `gradle/libs.versions.toml` first (`[versions]`, `[libraries]`, `[bundles]`), then reference as `libs.<alias>` or `libs.bundles.<name>`.
- Pin via BOMs where possible — `enforcedPlatform(libs.<bom>)` for Spring Boot, JUnit, SLF4J. Coordinates pulled in by a BOM are declared without a `version.ref`.
- Lock files are mandatory: every subproject has `dependencyLocking { lockAllConfigurations() }`. Commit `gradle.lockfile` alongside any dependency change — regenerate with `./gradlew :<subproject>:dependencies --write-locks`.
- Adding or replacing a framework/library/infra component requires an ADR (see [adr.md rule](adr.md)).
- Root `build.gradle` holds shared config (Java toolchain, common deps, plugin application); each service/shared module has its own `build.gradle`. Groovy DSL only — not `.gradle.kts`. The file extension must be `.gradle`, never `.gradle.kts`.
- Every new subproject (service or shared module) must be registered in the root `settings.gradle` with `include '<name>'` before Gradle can see it. `scripts/new-service.sh` does this automatically for services.
- Container images are built with the **Jib** plugin — no Dockerfile. Jib's Gradle plugin does not support Gradle's configuration cache yet; mark its tasks `notCompatibleWithConfigurationCache(...)` in the service's `build.gradle` rather than disabling the cache repo-wide.
- `./gradlew buildHealth` must report clean for every module. "Starter"-shaped dependencies (Spring Boot starters, `archunit-junit5`, `junit-jupiter`) are empty aggregator POMs — the classes a service imports live in their transitive deps — so `buildHealth` will flag them as "unused, declare the transitive artifact directly" unless grouped. Root `build.gradle`'s `dependencyAnalysis { structure { bundle(...) } }` block already covers the `spring`/`springdoc`/`archunit`/`junit` groups; when a new starter-shaped dependency (e.g. a Postgres driver + Testcontainers, a Pub/Sub client) produces the same false positive, extend the matching bundle (or add a new one) with `includeGroup(...)` rather than declaring the transitive artifact directly or suppressing the warning per-module.
- Don't pre-declare a dependency "for later" in a module's `build.gradle` — `scripts/new-service.sh` deliberately keeps its generated `build.gradle` to only what a bare scaffold uses; add Lombok/MapStruct/`spring-boot-starter-validation`/Mockito/AssertJ/etc. when the first feature that needs them actually lands, not before. Unused pre-declarations are exactly what `buildHealth` is there to catch. **This rule overrides task lists**: if a task bundles "add deps" into a skeleton layer but the actual consumer (migration, adapter, import) ships in a later layer, split the additions — declare only the deps whose types appear in the current layer's code, defer the rest to the layer that first uses them.
