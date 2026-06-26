# Retro: implementing `add-account-scaffold`

**Date:** 2026-06-26
**Change:** [openspec/changes/add-account-scaffold](../../openspec/changes/add-account-scaffold/)
**Context:** `account-service` is the **first real service** ever built in this mono-repo. Every piece of
shared tooling it touched — `scripts/new-service.sh`, `config/archunit/ConventionArchTest.java.template`,
`config/checkstyle/checkstyle.xml`, the `buildHealth`/dependency-analysis setup, the Jib plugin, the
`.claude/rules/*.md` docs — had been *authored* but never *exercised* against real code. This retro exists
because that combination produced a disproportionate number of "decisions" relative to the size of the
change (one controller, one endpoint, one Helm chart).

## Decision log

| # | Decision | Why it came up | Resolution | Asked user? |
|---|----------|-----------------|------------|--------------|
| 1 | Module/chart path: root-level (`account-service/`, `helm/account-service/`) vs OpenSpec-artifact-assumed (`services/account-service/`, `services/account-service/deploy/helm/...`) | `scripts/new-service.sh` and `helm/README.md` scaffold at repo root; the proposal/design/specs/tasks for this change assumed a `services/` prefix that doesn't exist anywhere in the repo | Followed existing tooling; rewrote the path references in `proposal.md`, `design.md`, `tasks.md`, `specs/helm-deployment/spec.md`, and `.claude/skills/deploy-local/skill.md` | Yes |
| 2 | Controller wiring: keep `@RestController` + default component scan vs explicit `@Bean` registration with scan exclusion filters | [controllers.md](../../.claude/rules/controllers.md) said "no `@Component`/`@Controller`/`@RestController` scanning — wire via `@Configuration` + `@Bean`", which is not literally satisfiable (Spring MVC needs the annotation for handler-mapping detection) and isn't what the ArchUnit template actually enforces (only `@Component`/`@Service` are banned) | Kept `@RestController` + default scan; reworded controllers.md to remove the contradiction | Yes |
| 3 | ArchUnit rules failing with `AssertionError: ... failed to check any classes` on `model/`, `port/` etc. | Those packages only contain `.gitkeep` — no classes — in a scaffold with no persistence/messaging yet; ArchUnit's `failOnEmptyShould` defaults to `true` | Added `.allowEmptyShould(true)` to the 4 affected rules in the template, regenerated account-service's copy | No (unambiguous bug) |
| 4 | `checkstyleMain` failing outright: `cannot initialize module IllegalImport - Property 'message' does not exist` | `checkstyle.xml`'s `IllegalImport` module had a `message` property that module doesn't support; nothing had ever run `checkstyleMain` against real Java before | Removed the unsupported property | No (unambiguous bug) |
| 5 | `buildHealth` flagging Spring Boot starters as "unused, declare transitive artifact directly" | Starters are empty aggregator POMs; the dependency-analysis plugin's heuristics don't know that without help | Added `dependencyAnalysis { structure { bundle(...) } }` in root `build.gradle` for spring/springdoc/archunit/junit groups | No (documented standard fix) |
| 6 | `buildHealth` flagging Lombok, MapStruct (+processors), `spring-boot-starter-validation` as genuinely unused | `new-service.sh` pre-declares these for every new service in anticipation of near-term use; this Hello-only scaffold doesn't exercise any of them | Trimmed them from `account-service/build.gradle` (per your choice); `scripts/new-service.sh`'s template was deliberately **not** changed, so future scaffolds will hit the same fork | Yes |
| 7 | `TestRestTemplate` not found | Removed in Spring Framework 7 / Boot 4.1, replaced by `RestTestClient` | Used `RestTestClient.bindToServer()` | No (API fact, not a judgment call) |
| 8 | `jibDockerBuild` failing under Gradle's configuration cache (`Task.project` at execution time unsupported) | Jib's Gradle plugin doesn't support config cache yet; repo has `org.gradle.configuration-cache=true` globally | Marked Jib tasks `notCompatibleWithConfigurationCache(...)` instead of disabling the cache repo-wide | No (standard Gradle escape hatch) |
| 9 | `helm-charts.md` documents `values-<env>.yaml` as part of the standard layout; this chart doesn't have one | Not required by this change's spec/tasks; design.md explicitly favors minimalism (no env-specific Helm values yet, profile selection is via `--set springProfile=`) | Left it out, flagged here rather than asking (low-stakes, reversible) | No |

## Analysis

Two decisions (#1, #2) were genuine **judgment calls** worth a human in the loop — they set precedent for
every future service. The other seven were **latent bugs or gaps in shared tooling that had simply never
been run**. That's the real finding: this repo had a lot of prescriptive documentation and config (rules,
ArchUnit template, Checkstyle config, dependency-analysis setup, a scaffolding script) but **zero end-to-end
validation** of any of it before this change. Each piece was individually plausible on paper and untested in
practice — there was no service to run it against until now.

A secondary pattern: three of the nine items (#1, #6, and to a lesser extent #9) trace back to **the
OpenSpec proposal being authored without grounding it in the actual scaffolding tooling** (`new-service.sh`,
`helm/README.md`). The proposal assumed a directory convention that doesn't exist anywhere in the repo.

## Suggested improvements

### 1. Add a scaffold smoke test (highest leverage)
Bugs #3, #4, and the #5/#6 tension would all have surfaced automatically, before any real feature work, if
something ran `scripts/new-service.sh <throwaway-name>` and then `test`, `checkstyleMain`, `buildHealth`, and
`spotlessCheck` against the freshly generated module — then tore it down. Suggest a
`scripts/verify-scaffold.sh` (or a periodic CI job) that does exactly this. This is the single change most
likely to prevent a repeat of this retro for the *next* repo-wide tooling change.

### 2. Resolve the `new-service.sh` buildHealth tension explicitly
Right now, `scripts/new-service.sh` pre-declares Lombok/MapStruct/validation for every new service, which
guarantees a "dirty" `buildHealth` until the first real feature lands (confirmed acceptable for this change,
but it'll resurface for the next scaffolded service). Pick one and document it in
[new-service skill.md](../../.claude/skills/new-service/SKILL.md):
- **(a)** Trim the script's default dependency set to only what a bare Hello-style scaffold uses, and
  document "add Lombok/MapStruct/validation when you add your first feature that needs them" — keeps
  `buildHealth` clean from minute one (consistent with how this change resolved it for `account-service`).
- **(b)** Keep pre-declaring, but have the script also emit a commented `dependencyAnalysis { issues {
  onUnusedDependencies { exclude(...) } } }` block explaining why, so `buildHealth` doesn't flag intentional
  pre-declarations as bugs.

Recommend (a) for consistency with what this change just did.

### 3. Document the bundle pattern in `build-gradle.md`
The `dependencyAnalysis { structure { bundle(...) } }` fix for Spring-Boot-starter false positives
(root `build.gradle`) is non-obvious and will need extending the next time a new "starter"-shaped dependency
(Postgres driver + Testcontainers, a Pub/Sub client, etc.) is added. Add a short note to
[build-gradle.md](../../.claude/rules/build-gradle.md) pointing future contributors at the existing bundles
and explaining when/why to extend them.

### 4. Audit the remaining untested rule files
`controllers.md` turned out to assert something not literally satisfiable, and was only caught because this
change wrote the first controller. `services.md`, `persistence-adapters.md`, and `messaging-adapters.md`
make similarly confident claims that have **never been checked against real code** (no service, no
persistence, no messaging exists yet). Suggest: when the *next* change introduces the first real
service-layer class, persistence adapter, or messaging adapter, do the same kind of quick sanity pass on the
corresponding rule file before treating it as settled — don't assume untested prose is correct just because
it reads cleanly.

### 5. Ground OpenSpec proposals in actual scaffolding tooling
The `services/` vs root-level path mismatch happened because the proposal was written without checking
`scripts/new-service.sh` or `helm/README.md`. Suggest adding a step to the `openspec-propose` skill (or its
prompt template): before finalizing a proposal that scaffolds a new module/chart, grep the repo for existing
scaffolding scripts and READMEs relevant to the proposed change, and align paths/conventions with what they
actually produce.

### 6. Small fixes worth doing opportunistically
- [helm-charts.md](../../.claude/rules/helm-charts.md) states every chart has `values-<env>.yaml`; relax the
  wording to "as needed" so it doesn't read as a hard requirement the first real chart already violates.
- [README.md](../../README.md) links to `docs/runbooks/TEMPLATE.md`, which doesn't exist — pre-existing
  broken link, unrelated to this change but found while exploring it.
- Comment in `config/archunit/ConventionArchTest.java.template` explaining *why* the four rules have
  `.allowEmptyShould(true)`, so a future contributor adding the first real `model`/`port` class doesn't
  "helpfully" revert it thinking it's leftover cruft.
