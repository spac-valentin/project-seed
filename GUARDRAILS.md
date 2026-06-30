 # Guardrails

Catalog of every mechanism in this repo that stops an AI agent (or human) from producing code that drifts from project standards, architecture, or conventions. Grouped by enforcement layer — strongest first.

---

## 1. Build-time enforcement (hard fail)

Blocks the build / `Stop` hook / commit. Cannot be ignored without explicit override.

### 1.1 ArchUnit — `config/archunit/ConventionArchTest.java.template`

Copied into every service by `scripts/new-service.sh`. Runs as part of `./gradlew test`. Rules:

| Rule | Enforces |
|------|----------|
| `domain_model_must_not_depend_on_spring` | `model/` cannot import `org.springframework..`, `jakarta.persistence..`, `jakarta.validation..` |
| `services_must_not_depend_on_adapters` | `port/` cannot depend on `persistence/`, `messaging/`, `config/` |
| `no_field_injection` | No `@Autowired` on fields — constructor injection only |
| `no_component_annotation` | No `@Component` — wire beans via `@Configuration` + `@Bean` |
| `no_service_annotation` | No `@Service` — same reason |
| `no_optional_fields` | `Optional` is return-type only, never a field |
| `outbound_ports_must_be_suffixed` | All classes in `port/` end with `Port` |
| `no_pageable_in_domain` | No Spring `Pageable` in `model/` |
| `no_impl_suffix` | No `*Impl` class names — name after use-case |
| `domain_exceptions_must_extend_runtime_exception` | `exception/` types ending in `Exception` must be unchecked |
| `feature_services_must_not_be_transactional` | `*Service` methods cannot carry `@Transactional` — boundary belongs on adapter |
| `aggregate_roots_must_not_be_records` | Classes extending `AggregateRoot` cannot be records |
| `no_standard_streams` | Bans `System.out` / `System.err` |
| `no_java_util_logging` | SLF4J only |

### 1.2 Checkstyle — `config/checkstyle/checkstyle.xml`

Severity `error`, `maxErrors=0`, `maxWarnings=0` (root `build.gradle:69-71`). Runs via `./gradlew checkstyleMain checkstyleTest`. Bans:

- `System.out`/`err` `print*` calls (`NoSystemOut`)
- Lombok `@Data` (`NoLombokData`)
- Lombok `import lombok.Value` (`NoLombokValue`)
- Lombok `@Getter` / `@Setter` (`NoLombokGetterSetter`)
- MapStruct `componentModel = "spring"` — would generate `@Component` (`NoMapStructSpringComponentModel`)
- Legacy date imports: `java.util.Date`, `java.sql.Date`, `java.sql.Timestamp` (`BannedLegacyDateImports`)

### 1.3 Spotless — root `build.gradle:50-62`

Auto-format with Google Java Format. Banned in formatter:

- Wildcard imports (`forbidWildcardImports`)
- Module imports (`forbidModuleImports`)
- Unused imports (`removeUnusedImports`)
- Annotation formatting + cleanthat refactors

Run via `./gradlew spotlessApply`.

### 1.4 Gradle version-pin guard — `scripts/check-gradle-versions.sh`

Greps every `build.gradle` for hardcoded `group:artifact:version` strings. Exit 1 if found. Wired as Gradle task `checkGradleVersions` (root `build.gradle:103-107`) and run by `scripts/lint.sh`. Forces all versions through `gradle/libs.versions.toml`.

### 1.5 Dependency locking — root `build.gradle:43-45`

`dependencyLocking { lockAllConfigurations() }` for every subproject. `gradle.lockfile` must exist and match — Gradle resolution fails otherwise. Forces explicit commit of any dependency change.

### 1.6 Build Health — `com.autonomousapps.build-health` plugin

`./gradlew buildHealth` flags unused / misused / undeclared transitive dependencies. `scripts/lint.sh` reads `build/reports/dependency-analysis/build-health-report.txt` and marks `failed=true` if non-empty. Bundling for starter-shaped artifacts is centralised in root `build.gradle:13-40` (groups: `spring`, `springdoc`, `archunit`, `junit`).

### 1.7 Stop hook — `.claude/settings.json:12-23`

After every assistant turn the harness runs `./scripts/lint.sh`, which executes Spotless, Checkstyle, PMD, ErrorProne+NullAway (via `compileJava compileTestJava`), Build Health, and `checkGradleVersions` (when any `*.java` or `build.gradle` is dirty). With `--strict`, non-zero exit blocks turn completion. Tests are intentionally excluded (too slow per turn — ArchUnit included). Forbidden-APIs, Modernizer, and SpotBugs are wired in `build.gradle` but **deferred** in the lint pipeline pending Java 25 support in their ASM dependencies.

### 1.8 Commit-msg hook — `.githooks/commit-msg`

Activated by `./gradlew installGitHooks`. Rejects any first line not matching `^(feat|fix|docs|style|refactor|test|chore|ci|perf|build)(\(.+\))?: .{1,}`. Warns when description starts with uppercase. Allows `Merge`/`Revert`/`fixup!`/`squash!`.

### 1.9 Java toolchain — Java 25

Pinned in root `build.gradle` / `gradle.properties`. Configuration cache + parallel build on (`gradle.properties`), which surfaces order-of-evaluation bugs early.

### 1.10 ErrorProne — `net.ltgt.errorprone` plugin

Runs inside `javac`. Default check set at `ERROR`. Catches API misuse, equality bugs, mutable enums, time-zone defaults, ignored `Future` returns, `Optional.get()` without `isPresent()`, missing `@Override`, broken `String.format`, etc. Build red on any finding. Generated code excluded via `excludedPaths`.

### 1.11 NullAway — ErrorProne plug-in

Flow-sensitive null analysis at compile time, configured at `ERROR`. JSpecify mode on (`NullAway:JSpecifyMode=true`); scope limited to packages marked `@NullMarked` (`NullAway:OnlyNullMarked=true`) so adoption is incremental. `TreatGeneratedAsUnannotated=true` skips MapStruct / Lombok output. Once a package is `@NullMarked`, every reference is `@NonNull` unless explicitly `@Nullable`, and the compiler proves no null reaches a non-nullable slot.

### 1.12 Forbidden-APIs — `de.thetaphi.forbiddenapis` plugin _(deferred)_

> **Status:** wired in `build.gradle`, **not** invoked by `scripts/lint.sh`. The bundled ASM in the latest plugin (3.9) cannot parse Java 25 class files. Re-enable the `forbiddenApisMain forbiddenApisTest` line in `lint.sh` once a plugin release ships with Java 25 support.


Bytecode-level ban on specific class/method signatures across the whole classpath (closes Checkstyle's source-import-only loophole). Signature file: `config/forbidden-apis/signatures.txt`. Bans:

- Legacy date types (`java.util.Date`, `Calendar`, `SimpleDateFormat`, `java.sql.{Date,Time,Timestamp}`)
- `System.out` / `System.err` / `PrintStream#print*`
- `Thread#sleep`
- Locale-dependent `String#toLowerCase()` / `toUpperCase()` / `format`
- Charset-dependent `String#getBytes()` / `new String(byte[])`
- `Math#random`
- `Object#finalize`

Plus bundled signatures `jdk-unsafe`, `jdk-deprecated`, `jdk-non-portable`, `jdk-reflection`.

### 1.13 Modernizer — `com.github.andygoossens.gradle-modernizer-plugin` _(deferred)_

> **Status:** wired in `build.gradle`, **not** invoked by `scripts/lint.sh`. Same ASM/Java-25 lag as Forbidden-APIs. Re-enable the `modernizer` line in `lint.sh` once the plugin supports Java 25 bytecode.


Bytecode scan that forces modern JDK idioms over legacy equivalents (`List.copyOf` over `Collections.unmodifiableList`, `List.of` over `Arrays.asList`, `Boolean.parseBoolean` over `Boolean.valueOf(String)`, etc.). `failOnViolations=true`, `includeTestClasses=true`. Keeps the Java 25 codebase from accumulating Java 6/7 idioms.

### 1.14 PMD — built-in Gradle `pmd` plugin

Rule set `config/pmd/ruleset.xml`. Enabled categories: `bestpractices`, `errorprone`, `multithreading`, `performance`, `security`, `design` (with narrow excludes). Hard complexity gates: cyclomatic `methodReportLevel=10` / `classReportLevel=80`, cognitive `reportLevel=15`, NPath `200`, max parameters `6`. `ignoreFailures=false`.

### 1.15 SpotBugs + FindSecBugs — `com.github.spotbugs` plugin _(deferred)_

> **Status:** wired in `build.gradle`, **not** invoked by `scripts/lint.sh`. SpotBugs 4.9 cannot analyse Java 25 bytecode. Re-enable the `spotbugsMain spotbugsTest` line in `lint.sh` once SpotBugs ships Java 25 support.


Bytecode analyser at `effort=MAX`, `reportLevel=LOW`. `FindSecBugs` plugin wired via `spotbugsPlugins` for lightweight SAST (SQLi, weak crypto, hard-coded credentials, path traversal, SSRF, XSS). Exclude filter `config/spotbugs/exclude.xml` skips generated code, MapStruct `*Impl`, Lombok `Builder` inner classes, and `EI_EXPOSE_REP*` on `model/` (immutable by convention).

### Wiring

All 1.10–1.15 are applied inside the root `build.gradle` `afterEvaluate` block, so every Java subproject inherits them automatically — same lifecycle as Checkstyle/Spotless. Plugin versions are pinned in `settings.gradle` `pluginManagement` and aliases live in `gradle/libs.versions.toml`. `scripts/lint.sh` runs `forbiddenApis*`, `modernizer`, `pmd*`, `spotbugs*`, `compileJava` (ErrorProne + NullAway) on every Stop hook when any `*.java` / `build.gradle` is dirty.

---

## 2. Agent-facing rule files (loaded on file match)

`.claude/rules/*.md` — each file has a `paths:` frontmatter glob. Claude Code auto-loads the matching file when reading any file under that glob, injecting the rules into context before edits. Index: `.claude/rules/README.md`.

| Rule file | Glob | What it constrains |
|-----------|------|--------------------|
| `java-general.md` | `**/*.java` | Naming, immutability, records vs Lombok, `Optional`-as-return-only, `java.time`-only, parse-don't-validate, unchecked exceptions, `@NonNull` contract, constructor DI, SLF4J levels, comments policy |
| `domain-model.md` | `**/model/**/*.java` | No Spring/JPA/validation imports, immutable POJOs, `AggregateRoot` rules, event accumulation, no `Pageable` |
| `outbound-ports.md` | `**/port/**/*.java` | `Port` suffix, interfaces only, no adapter deps, no inbound ports by default |
| `persistence-adapters.md` | `**/persistence/**/*.java` | JPA entity separation, MapStruct mapping, repository registration rules, `@Transactional` placement |
| `messaging-adapters.md` | `**/messaging/**/*.java` | Publishers behind ports, idempotent subscribers, subscriber placement |
| `controllers.md` | `**/*Controller.java` | URI versioning, HTTP status conventions, RFC 9457 Problem Details (no custom envelopes), `@Valid` on bodies, OpenAPI via springdoc, `@RestController` scan exception |
| `services.md` | `**/*Service.java` | Feature-package location, port deps only, manual unit test (no Spring), no `@Transactional`, domain exceptions only |
| `mappers-dtos.md` | `**/*Mapper.java`, `**/*Request.java`, `**/*Response.java` | MapStruct everywhere, DTO records in feature package, `@Mapper(componentModel="default")` only, Lombok-before-MapStruct AP order |
| `tests.md` | `**/src/test/**/*.java` | Library set, location-based classification, GWT structure, naming, Instancio data, boundary mocking, ~70% coverage guideline |
| `build-gradle.md` | `**/build.gradle`, `**/libs.versions.toml` | Version-catalog-only, BOM pinning, Groovy DSL only, lockfile commits, ADR-required for new framework, no pre-declared deps, Jib config-cache opt-out |
| `shared-modules.md` | `shared/**` | `shared/common/` business-agnostic, `shared/test-fixtures/` rules, dependency direction |
| `helm-charts.md` | `helm/**` | One chart per service, image tag policy, lint requirement |
| `adr.md` | `docs/adr/**/*.md` | When an ADR is required, three mandated sections, `adr new` workflow |
| `git-workflow.md` | `**/COMMIT_EDITMSG`, `**/.githooks/**` | Branch naming, squash-merge default, Conventional Commits |
| `config.md` | `**/config/**/*.java` | `@Configuration`-only, one class per area, `@EnableJpaRepositories` location |
| `exceptions.md` | `**/exception/**/*.java`, `**/*ControllerAdvice.java`, `**/*Exception.java` | Exception package layout, unchecked base, RFC 9457 mapping, one handler per type, HTTP-status mapping |

---

## 3. Agent baseline context (always loaded)

Pulled into every Claude Code session via `CLAUDE.md` → `AGENTS.md`.

- **`AGENTS.md`** — architecture overview, vertical-slice layout, package naming, build/lint/test commands, the "Common Tasks" recipes for new endpoint / new Pub/Sub consumer / new publisher / new shared utility.
- **`docs/conventions/CONVENTIONS.md`** — single index of every rule, ADR, runbook, and tooling artefact.
- **`.claude/rules/README.md`** — discovery index for the glob-scoped rules above.

---

## 4. Scaffolding guardrails

Mechanisms that *prevent* drift by generating correct structure instead of relying on the agent to remember it.

- **`scripts/new-service.sh`** (skill: `new-service`) — generates `model/`, `port/`, `persistence/`, `messaging/`, `exception/`, `config/`, feature-package placeholder, `<Service>Application.java`, `application.yml`, `build.gradle` with only minimal deps, `ConventionArchTest.java` from the template, registers the module in `settings.gradle`, writes `gradle.lockfile`.
- **`.claude/skills/update-deps`** — drives `./gradlew versionCatalogUpdate` and the per-subproject `--write-locks` regeneration. Removes the temptation to edit `libs.versions.toml` by hand.
- **`.claude/skills/git-wiki`** — captures hard-won project knowledge into `.wiki/` for future sessions, preventing repeated mistakes.
- **`.claude/skills/deploy-local`** — standardises local OrbStack deployment so agents don't invent ad-hoc commands.

---

## 5. Agent roster guardrails

`.claude/agents/gem-*.agent.md` — specialised subagents with narrow scopes (planner, implementer, reviewer, critic, debugger, designer, devops, documentation-writer, code-simplifier, browser-tester, mobile-tester, mobile-implementer, mobile-designer, researcher, skill-creator, orchestrator). Routing work to the right agent constrains its tool surface and prompt to that role, reducing the chance of out-of-scope changes.

---

## 6. ADR requirement (process guardrail)

`build-gradle.md` and `adr.md` both require an ADR before:

- Adding or replacing a framework, library, or infra component.
- Changing service or system architecture.
- Introducing a new communication pattern/protocol.
- Significantly changing the testing strategy or build pipeline.

An ADR is a forcing function — the agent must articulate Context / Decision / Consequences before code lands.

---

## 7. CI guardrails (planned)

`.github/workflows/README.md` defines the minimum CI surface to add once services ship:

| Workflow | Trigger | Purpose |
|----------|---------|---------|
| `ci.yml` | push / PR | `./gradlew check buildHealth` + `scripts/lint.sh` |
| `release.yml` | tag push | `./gradlew :<service>:jib` |

Currently no workflows are committed — CI enforcement is aspirational until populated.

---

## 8. Summary of layers

| Layer | Mechanism | Failure mode |
|-------|-----------|--------------|
| Compile / test | ArchUnit, Spotless, Checkstyle, Build Health, version guard, dependency locks | Build red |
| Turn boundary | `Stop` hook → `scripts/lint.sh` (`--strict`) | Turn blocked |
| Commit | `.githooks/commit-msg` Conventional Commits regex | Commit rejected |
| Edit-time (agent context) | `.claude/rules/*.md` glob-scoped auto-load | Agent has rules before writing |
| Session baseline | `CLAUDE.md` → `AGENTS.md` → `docs/conventions/CONVENTIONS.md` | Agent oriented before any task |
| Scaffolding | `scripts/new-service.sh`, skills, `ConventionArchTest.java.template` | Correct structure by construction |
| Process | ADR requirement for architectural change | Decisions documented before code |
| Roster | `gem-*` subagents with role-scoped tools/prompts | Out-of-scope changes discouraged |
| CI (planned) | `ci.yml`, `release.yml` | Drift caught pre-merge |
