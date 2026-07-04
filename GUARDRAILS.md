 # Guardrails

Catalog of every mechanism in this repo that stops an AI agent (or human) from producing code that drifts from project standards, architecture, or conventions. Grouped by enforcement layer — strongest first.

---

## 1. Build-time enforcement (hard fail)

Blocks the build / `Stop` hook / commit. Cannot be ignored without explicit override.

### 1.1 ArchUnit — `config/archunit/ConventionArchTest.java.template`

Copied into every service's `src/archTest/java` by `scripts/new-service.sh`. ArchUnit tests live in their own `archTest` source set (wired by the root `build.gradle` `testing.suites` block — no Spring context, runs in seconds), so they execute on **every lint pass** (`scripts/lint.sh` via `lintAll`) and as part of `./gradlew check` — not just when the slow test suite runs. Rules:

| Rule | Enforces |
|------|----------|
| `domain_model_must_not_depend_on_spring` | `model/` cannot import `org.springframework..`, `jakarta.persistence..`, `jakarta.validation..` |
| `ports_must_not_depend_on_adapters` | `port/` cannot depend on `persistence/`, `messaging/`, `config/` |
| `feature_services_must_depend_on_ports_not_adapters` | `*Service` classes outside adapter packages cannot depend on `persistence/`, `messaging/`, `config/` — infrastructure is reached through `port/` interfaces only |
| `controllers_must_not_bypass_feature_services` | `*Controller` classes cannot depend on `persistence/`, `messaging/`, or `port/` — controllers call feature services |
| `no_field_injection` | No `@Autowired` on fields — constructor injection only |
| `no_component_annotation` | No `@Component` — wire beans via `@Configuration` + `@Bean` |
| `no_service_annotation` | No `@Service` — same reason |
| `no_optional_fields` | `Optional` is return-type only, never a field |
| `outbound_ports_must_be_suffixed` | All classes in `port/` end with `Port` |
| `no_pageable_in_domain` | No Spring `Pageable` in `model/` |
| `no_impl_suffix` | No `*Impl` class names — name after use-case |
| `domain_exceptions_must_extend_runtime_exception` | `exception/` types ending in `Exception` must be unchecked |
| `feature_services_must_not_be_transactional` | `*Service` methods cannot carry `@Transactional` — boundary belongs on adapter |
| `feature_services_must_not_be_transactional_at_class_level` | Same, for class-level `@Transactional` (the method rule alone missed it) |
| `aggregate_roots_must_not_be_records` | Classes extending `AggregateRoot` cannot be records |
| `no_standard_streams` | Bans `System.out` / `System.err` |
| `no_java_util_logging` | SLF4J only |

### 1.2 Checkstyle — `config/checkstyle/checkstyle.xml`

Severity `error`, `maxErrors=0`, `maxWarnings=0` (root `build.gradle`). Runs via `./gradlew checkstyleMain checkstyleTest`. Bans:

- `System.out`/`err` `print*` calls (`NoSystemOut`)
- Lombok `@Data` (`NoLombokData`)
- Lombok `import lombok.Value` (`NoLombokValue`)
- Lombok `@Getter` / `@Setter` (`NoLombokGetterSetter`)
- MapStruct `componentModel = "spring"` — would generate `@Component` (`NoMapStructSpringComponentModel`)
- Legacy date imports: `java.util.Date`, `java.sql.Date`, `java.sql.Timestamp` (`BannedLegacyDateImports`)

### 1.3 Spotless — root `build.gradle`

Auto-format with Google Java Format. Banned in formatter:

- Wildcard imports (`forbidWildcardImports`)
- Module imports (`forbidModuleImports`)
- Unused imports (`removeUnusedImports`)
- Annotation formatting + cleanthat refactors

Run via `./gradlew spotlessApply`.

### 1.4 Gradle version-pin guard — `scripts/check-gradle-versions.sh`

Greps every `build.gradle` for hardcoded `group:artifact:version` strings **and** `toolVersion = "x.y.z"` assignments. Exit 1 if found. Wired as Gradle task `checkGradleVersions` (root `build.gradle`) and run by `scripts/lint.sh`. Forces all versions through `gradle/libs.versions.toml`. The single sanctioned exemption: Gradle *plugin* versions in `settings.gradle` `pluginManagement` (the script only scans `build.gradle` files, so the exemption is structural).

### 1.5 Dependency locking — root `build.gradle`

`dependencyLocking { lockAllConfigurations() }` for every subproject. `gradle.lockfile` must exist and match — Gradle resolution fails otherwise. Forces explicit commit of any dependency change.

### 1.6 Build Health — `com.autonomousapps.build-health` plugin

`./gradlew buildHealth` flags unused / misused / undeclared transitive dependencies. `scripts/lint.sh` reads `build/reports/dependency-analysis/build-health-report.txt` and marks `failed=true` if non-empty. Bundling for starter-shaped artifacts is centralised in the root `build.gradle` `dependencyAnalysis` block (groups: `spring`, `springdoc`, `archunit`, `junit`, `flyway`, `postgres`, `testcontainers`); the `archTest` source set is excluded from analysis (its deps are root-injected).

### 1.7 Stop hook — `.claude/settings.json`

After every assistant turn the harness runs `./scripts/lint.sh --strict`. When any `*.java` or `build.gradle` is dirty, the script makes **one** Gradle invocation of the root `lintAll` aggregate task (`--continue`, so all failures surface in a single run): Spotless **check**, Checkstyle, PMD, Forbidden-APIs, Modernizer, SpotBugs+FindSecBugs, ErrorProne+NullAway (`compileJava compileTestJava`), ArchUnit (`archTest`), and Build Health — plus the bash-side `check-gradle-versions.sh`. Non-zero exit blocks turn completion.

Two deliberate choices:

- **`spotlessCheck`, never `spotlessApply`** — a Stop hook must not mutate the working tree behind the agent's back (file snapshots go stale and subsequent edits mis-anchor). On formatting failure the agent runs `./gradlew spotlessApply` itself.
- **`./gradlew test` excluded** — Spring-context suites are too slow for a per-turn hook. ArchUnit is *not* excluded anymore: it lives in the `archTest` source set (no Spring) and runs every turn.

### 1.8 Commit-msg hook — `.githooks/commit-msg`

Activated by `./gradlew installGitHooks`. Rejects any first line not matching `^(feat|fix|docs|style|refactor|test|chore|ci|perf|build)(\(.+\))?: .{1,}`. Warns when description starts with uppercase. Allows `Merge`/`Revert`/`fixup!`/`squash!`.

### 1.9 Java toolchain — Java 25

Pinned in root `build.gradle` / `gradle.properties`. Configuration cache + parallel build on (`gradle.properties`), which surfaces order-of-evaluation bugs early.

### 1.10 ErrorProne — `net.ltgt.errorprone` plugin

Runs inside `javac`. Default check set at `ERROR`. Catches API misuse, equality bugs, mutable enums, time-zone defaults, ignored `Future` returns, `Optional.get()` without `isPresent()`, missing `@Override`, broken `String.format`, etc. Build red on any finding. Generated code excluded via `excludedPaths`.

### 1.11 NullAway — ErrorProne plug-in

Flow-sensitive null analysis at compile time, configured at `ERROR`. JSpecify mode on (`NullAway:JSpecifyMode=true`); scope limited to packages marked `@NullMarked` (`NullAway:OnlyNullMarked=true`) so adoption is incremental. `TreatGeneratedAsUnannotated=true` skips MapStruct / Lombok output. Once a package is `@NullMarked`, every reference is `@NonNull` unless explicitly `@Nullable`, and the compiler proves no null reaches a non-nullable slot.

### 1.12 Forbidden-APIs — `de.thetaphi.forbiddenapis` plugin

> **Status:** active — runs on every lint pass via `lintAll` (plugin 3.10 parses Java 25 class files; verified against a scaffolded service).

Bytecode-level ban on specific class/method signatures across the whole classpath (closes Checkstyle's source-import-only loophole). Signature file: `config/forbidden-apis/signatures.txt`. Bans:

- Legacy date types (`java.util.Date`, `Calendar`, `SimpleDateFormat`, `java.sql.{Date,Time,Timestamp}`)
- `System.out` / `System.err` / `PrintStream#print*`
- `Thread#sleep`
- Locale-dependent `String#toLowerCase()` / `toUpperCase()` / `format`
- Charset-dependent `String#getBytes()` / `new String(byte[])`
- `Math#random`
- `Object#finalize`

Plus bundled signatures `jdk-unsafe`, `jdk-deprecated`, `jdk-non-portable`, `jdk-reflection`.

### 1.13 Modernizer — `com.github.andygoossens.gradle-modernizer-plugin`

> **Status:** active — runs on every lint pass via `lintAll` (verified on Java 25 bytecode).

Bytecode scan that forces modern JDK idioms over legacy equivalents (`List.copyOf` over `Collections.unmodifiableList`, `List.of` over `Arrays.asList`, `Boolean.parseBoolean` over `Boolean.valueOf(String)`, etc.). `failOnViolations=true`, `includeTestClasses=true`. Keeps the Java 25 codebase from accumulating Java 6/7 idioms.

### 1.14 PMD — built-in Gradle `pmd` plugin

Rule set `config/pmd/ruleset.xml`. Enabled categories: `bestpractices`, `errorprone`, `multithreading`, `performance`, `security`, `design` (with narrow excludes). Hard complexity gates: cyclomatic `methodReportLevel=10` / `classReportLevel=80`, cognitive `reportLevel=15`, NPath `200`, max parameters `6`. `ignoreFailures=false`.

### 1.15 SpotBugs + FindSecBugs — `com.github.spotbugs` plugin

> **Status:** active — runs on every lint pass via `lintAll` (SpotBugs 4.10.2 analyses Java 25 bytecode; verified against a scaffolded service).

Bytecode analyser at `effort=MAX`, `reportLevel=LOW`. `FindSecBugs` plugin wired via `spotbugsPlugins` for lightweight SAST (SQLi, weak crypto, hard-coded credentials, path traversal, SSRF, XSS). Exclude filter `config/spotbugs/exclude.xml` skips generated code, MapStruct `*Impl`, Lombok `Builder` inner classes, and `EI_EXPOSE_REP*` on `model/` (immutable by convention).

### 1.16 JaCoCo coverage gate — built-in Gradle `jacoco` plugin

`jacocoTestCoverageVerification` fails `./gradlew check` below **70% line coverage**. Excluded from measurement: `*Application` entry points, `config/` wiring, generated MapStruct `*MapperImpl` classes. The gate skips automatically while a module has no tests (no execution data), so a bare scaffold still builds; it binds the moment the first test lands. Tool version pinned in `gradle/libs.versions.toml` (`jacoco`).

### Wiring

All 1.10–1.16 are applied inside the root `build.gradle` `afterEvaluate` block, so every Java subproject inherits them automatically — same lifecycle as Checkstyle/Spotless. **Version pinning**: Gradle plugin versions live in `settings.gradle` `pluginManagement` — the single exemption from the catalog rule (the catalog has no `[plugins]` section by design). Library and tool versions (Checkstyle/PMD/SpotBugs/JaCoCo via `libs.versions.<x>.get()`) live in `gradle/libs.versions.toml`. Every subproject registers its lint tasks on the root `lintAll` aggregate, which `scripts/lint.sh` runs as a single Gradle invocation on every Stop hook when any `*.java` / `build.gradle` is dirty.

---

## 2. Agent-facing rule files (loaded on file match)

`.claude/rules/*.md` — each file has a `paths:` frontmatter glob. Claude Code auto-loads the matching file when reading any file under that glob, injecting the rules into context before edits. Index: `.claude/rules/README.md`.

**Write-time injection**: native rule loading triggers on *reads*, but a brand-new file is usually Written without any prior read — so a `PostToolUse` hook (`.claude/hooks/rules-injector.py`, wired in `.claude/settings.json` on `Write|Edit|MultiEdit`) matches the target path against every rule's globs and injects any not-yet-seen rule file into context immediately after the write (once per rule per session). The agent verifies what it just wrote against the rules and carries them into subsequent edits; the Stop-hook lint gate backstops anything that slips through.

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

- **`scripts/new-service.sh`** (skill: `new-service`) — generates `model/`, `port/`, `persistence/`, `messaging/`, `exception/`, `config/`, feature-package placeholder, `<Service>Application.java`, `application.yml`, `build.gradle` with only minimal deps (no test deps — they land with the first test), `ConventionArchTest.java` from the template into `src/archTest/java`, registers the module in `settings.gradle`, writes `gradle.lockfile`. A bare scaffold passes `scripts/lint.sh --strict` on turn one.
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
| Compile / test | ArchUnit, Spotless, Checkstyle, PMD, SpotBugs, Forbidden-APIs, Modernizer, ErrorProne+NullAway, JaCoCo coverage gate, Build Health, version guard, dependency locks | Build red |
| Turn boundary | `Stop` hook → `scripts/lint.sh --strict` → single `lintAll` invocation (includes ArchUnit `archTest`) | Turn blocked |
| Commit | `.githooks/commit-msg` Conventional Commits regex | Commit rejected |
| Edit-time (agent context) | `.claude/rules/*.md` glob-scoped auto-load on read + `rules-injector.py` PostToolUse hook on write | Agent has rules before/at writing |
| Session baseline | `CLAUDE.md` → `AGENTS.md` → `docs/conventions/CONVENTIONS.md` | Agent oriented before any task |
| Scaffolding | `scripts/new-service.sh`, skills, `ConventionArchTest.java.template` | Correct structure by construction |
| Process | ADR requirement for architectural change | Decisions documented before code |
| Roster | `gem-*` subagents with role-scoped tools/prompts | Out-of-scope changes discouraged |
| CI (planned) | `ci.yml`, `release.yml` | Drift caught pre-merge |
