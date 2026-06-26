---
title: "First-Service Tooling Fixes (add-account-scaffold)"
type: "bug-fix"
status: "active"
source_paths:
  - "config/archunit/ConventionArchTest.java.template"
  - "config/checkstyle/checkstyle.xml"
  - "build.gradle"
  - "account-service/build.gradle"
  - ".claude/rules/controllers.md"
  - "openspec/changes/add-account-scaffold/"
updated_at: "2026-06-26"
---

# First-Service Tooling Fixes

`account-service` (see [[account-service-hello-endpoint]]) is the first real service built in this repo. Every
piece of shared tooling it touched had been *authored* but never *exercised* against real code — this page
collects the bugs and gaps that surfaced as a result. Full distillation and suggested process improvements
(not yet acted on) live in
[docs/retros/2026-06-26-add-account-scaffold.md](../../docs/retros/2026-06-26-add-account-scaffold.md).

## ArchUnit template failed on empty packages

`config/archunit/ConventionArchTest.java.template`'s rules that scan `model/`/`port/` failed with
`AssertionError: ... failed to check any classes` because those packages contain only `.gitkeep` (no
persistence/messaging code exists yet). ArchUnit's `failOnEmptyShould` defaults to `true`. Fix: added
`.allowEmptyShould(true)` to the four affected rules (`domain_model_must_not_depend_on_spring`,
`services_must_not_depend_on_adapters`, `outbound_ports_must_be_suffixed`, `no_pageable_in_domain`), in both
the template and `account-service`'s generated copy.

## Checkstyle config had an unsupported property

`config/checkstyle/checkstyle.xml`'s `IllegalImport` module (bans legacy `java.util.Date`/etc. imports) had a
`message` property — that module doesn't support one. This broke `checkstyleMain` outright, repo-wide, the
first time it ever ran against real Java source. Fix: removed the property.

## buildHealth flagged Spring Boot starters as unused

Spring Boot starters (and `archunit-junit5`, `junit-jupiter`) are empty aggregator POMs — the classes a
service imports live in transitive deps. `buildHealth` (the `com.autonomousapps.build-health`/
dependency-analysis plugin) doesn't know that without help, and flagged every starter as "unused, declare the
transitive artifact directly instead." Fix: added `dependencyAnalysis { structure { bundle(...) } }` in root
`build.gradle` for `spring`/`springdoc`/`archunit`/`junit` groups — see [[build-quality-tooling]].

## buildHealth flagged genuinely pre-declared-but-unused deps

Separately, `scripts/new-service.sh` pre-declares Lombok, MapStruct, and `spring-boot-starter-validation` for
every new service in anticipation of near-term use — but a Hello-only scaffold doesn't exercise any of them
yet, and `buildHealth` correctly flagged that. Resolved (by explicit choice) by trimming those from
`account-service/build.gradle` rather than suppressing the warning. The script's own template was
deliberately **left unchanged** — the next scaffolded service will hit this same fork again. See the retro
for the open question of whether to change the script's defaults.

## `controllers.md` asserted something not literally possible

The rule said "no `@Component`/`@Controller`/`@RestController` scanning — wire via `@Configuration` +
`@Bean`." Spring MVC's handler-mapping needs `@RestController` (or `@Controller`) on the class for detection,
regardless of how the bean entered the context — and it isn't what ArchUnit's template actually enforces
(only `@Component`/`@Service` are banned). Fix: reworded the rule — controllers keep `@RestController` and
the default component scan; only services/business logic are wired explicitly via `@Configuration`+`@Bean`.
See [[coding-conventions]] and [[vertical-slice-architecture]].

## Jib doesn't support Gradle's configuration cache

`jibDockerBuild` failed under Gradle's configuration cache (`Task.project` accessed at execution time,
unsupported) — a known upstream Jib/Gradle-plugin limitation, not a repo misconfiguration. Fix: marked every
`jib*` task `notCompatibleWithConfigurationCache(...)` in `account-service/build.gradle`, rather than
disabling the cache repo-wide (`org.gradle.configuration-cache=true` in `gradle.properties` stays on for
everything else).

## Path convention mismatch (proposal vs. actual tooling)

The OpenSpec proposal/design/specs/tasks for `add-account-scaffold` assumed `services/account-service/...`
and a per-service `deploy/helm/` subdirectory — but `scripts/new-service.sh` and
[helm/README.md](../../helm/README.md) both scaffold at the repo root (`account-service/`, `helm/<service>/`).
Fix: rewrote the OpenSpec artifacts and `.claude/skills/deploy-local/skill.md` to match the actual tooling.
