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
| 3 | ArchUnit rules failing with `AssertionError: ... failed to check any classes` on `model/`, `port/` etc. | Those packages only contain `.gitkeep` — no classes — in a scaffold with no persistence/messaging yet; ArchUnit's `failOnEmptyShould` defaults to `true` | Added `.allowEmptyShould(true)` to the 4 affected rules in the template, regenerated account-service's copy. **Follow-up (2026-06-26):** running the trimmed `new-service.sh` against a fully empty scaffold (no feature code at all) surfaced the same failure on two more rules — `no_field_injection` and `no_optional_fields` — since their `noFields()` predicate has no package scope and a brand-new service has zero fields anywhere. Fixed the same way; verified with a throwaway scaffold, then removed it. | No (unambiguous bug) |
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

### 1. Add a scaffold smoke test (highest leverage) — intentionally not done
Bugs #3, #4, and the #5/#6 tension would all have surfaced automatically, before any real feature work, if
something ran `scripts/new-service.sh <throwaway-name>` and then `test`, `checkstyleMain`, `buildHealth`, and
`spotlessCheck` against the freshly generated module — then tore it down. A `scripts/verify-scaffold.sh` (or a
periodic CI job) doing exactly this would be the single change most likely to prevent a repeat of this retro
for the *next* repo-wide tooling change. **Explicitly excluded from the 2026-06-26 follow-up pass** — left for
a future decision rather than built speculatively.

### 2. Resolve the `new-service.sh` buildHealth tension explicitly — done 2026-06-26
Took option (a): trimmed `scripts/new-service.sh`'s generated `build.gradle` to only what a bare Hello-style
scaffold uses (Spring Boot web/actuator/springdoc, JUnit/ArchUnit/spring-data-commons for the generated test).
Lombok, MapStruct, `spring-boot-starter-validation`, Mockito, and AssertJ are no longer pre-declared — the
script's own "Next steps" output and [new-service SKILL.md](../../.claude/skills/new-service/SKILL.md) now say
to add them when the first feature that needs them lands. Verified by scaffolding a throwaway service and
confirming `buildHealth` came back clean except for two items that resolve naturally once any real
feature/test exists (`springdoc` and `junit-jupiter` only count as "used" once something actually calls
`@Operation`/`@Test`) — acceptable, not worth chasing further.

### 3. Document the bundle pattern in `build-gradle.md` — done 2026-06-26
Added a note to [build-gradle.md](../../.claude/rules/build-gradle.md) pointing at root `build.gradle`'s
`dependencyAnalysis { structure { bundle(...) } }` block and explaining when to extend an existing bundle vs.
add a new one for the next "starter"-shaped dependency. Also documented the Jib/configuration-cache
workaround there, and the "don't pre-declare for later" policy from item 2.

### 4. Audit the remaining untested rule files — done 2026-06-26
Re-read `services.md`, `persistence-adapters.md`, `messaging-adapters.md`, `domain-model.md`, and
`outbound-ports.md` with the same scrutiny that caught the `controllers.md` issue. Found one real instance of
the same bug class: `persistence-adapters.md` said persistence-layer beans are "wired via `@Configuration` +
`@Bean`, not `@Component`/`@Repository` scanning" — but Spring Data JPA repository *interfaces* aren't `@Bean`
wired at all; they're discovered via `@EnableJpaRepositories`' interface-scanning, a third mechanism distinct
from both classpath stereotype-scanning and manual bean definition. Fixed the rule to distinguish Spring Data
repository interfaces (interface-scanned, don't hand-write a `@Bean`) from hand-written adapter classes
(explicitly `@Bean`-wired, no stereotype annotation). `services.md`, `messaging-adapters.md`,
`domain-model.md`, and `outbound-ports.md` make no claims that turned out to be unachievable — left as-is.
Since there's still no real persistence/messaging code in the repo, this was a desk-check, not a
code-verified fix like `controllers.md`'s was — re-verify against real code once `add-list-accounts` (the
first change with a JPA repository) lands.

Also found, while verifying item 2 against a throwaway scaffold: `no_field_injection` and `no_optional_fields`
in the ArchUnit template have the exact same "failed to check any classes" failure mode as the four rules
fixed during the original implementation, because their `noFields()` predicate isn't package-scoped and a
brand-new service has zero fields anywhere. Fixed the same way (`.allowEmptyShould(true)`).

### 5. Ground OpenSpec proposals in actual scaffolding tooling — done 2026-06-26
Added a step to both `.claude/skills/openspec-propose/SKILL.md` and `.claude/commands/opsx/propose.md` (the
two openspec-CLI-generated entry points for this skill): when an artifact scaffolds a new module/service/
chart, grep the repo for existing scaffolding scripts and READMEs relevant to it and align paths/conventions
with what they actually produce, before finalizing the proposal. Note: both files carry a `generatedBy`
marker from the `openspec` CLI tool — a future `openspec` sync could overwrite this edit; re-apply if so.

### 6. Small fixes worth doing opportunistically — done 2026-06-26
- [helm-charts.md](../../.claude/rules/helm-charts.md) relaxed: `values-<env>.yaml` is now "as needed," not
  implied-mandatory.
- `docs/runbooks/TEMPLATE.md` created — the link was broken not because the directory was abandoned, but
  because several *future* OpenSpec changes (`add-reconciliation`, `add-reverse-entry`) already plan to write
  `docs/runbooks/account-service-on-call.md` against a template that never existed yet.
- The `config/archunit/ConventionArchTest.java.template` comment explaining `.allowEmptyShould(true)` was
  already added during the original implementation session; confirmed present.
