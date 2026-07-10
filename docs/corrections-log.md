# Corrections Log

Mistakes made by AI agents during implementation, with lessons learned and guardrails proposed/implemented. Each entry links a specific correction to an automated check that prevents recurrence.

See the guardrail hierarchy in [.claude/skills/implement/skill.md](../.claude/skills/implement/skill.md#correction-protocol).

---

<!-- Entries below, newest first -->

## 2026-07-10 — Used raw String/UUID instead of JDK types and typed wrappers in domain model

**Context:** Layer 0 (Skeleton) of `add-list-accounts` change
**Mistake:** Defined `Account.currency` as `String` and `Account.id` as `UUID` instead of `java.util.Currency` and a typed `AccountId` wrapper. Deferred `AccountId` to Layer A because the task list placed it there, and used `String` for currency despite `java.util.Currency` already enforcing ISO-4217 at parse time.
**Correction:** Use JDK types (`java.util.Currency`) and typed ID wrappers (`AccountId`) from the start. "Parse, don't validate" — use types that make illegal state unrepresentable. Don't defer introducing a type to a later layer when the field already exists.
**Root cause:** Followed the task list layer assignment literally (A.2 = AccountId) and defaulted to `String` for currency out of laziness rather than checking whether a JDK type already covers the constraint.
**Guardrail proposed:** Claude rule update in `.claude/rules/domain-model.md` — prefer JDK value types and typed ID wrappers from the moment the field is introduced, not deferred.
**Guardrail status:** implemented

## 2026-07-07 — Dependencies added before first use

**Context:** Layer 0 (Skeleton) of `add-list-accounts` change
**Mistake:** Added `flyway-core`, `flyway-database-postgresql`, and `postgresql` to `build.gradle` in the skeleton layer, even though no Flyway migration or database code exists until Layer B. Followed the task list literally ("wire into build.gradle") instead of the existing build-gradle rule: "Don't pre-declare a dependency for later."
**Correction:** Dependencies should be added only when the first code that uses them lands — e.g., add Flyway when adding the first migration, not before.
**Root cause:** Treated the task list as the authority over the build-gradle convention rule. The task said "wire deps" so I wired all of them upfront, ignoring the rule that says to add only what's actually used.
**Guardrail proposed:** Update `.claude/rules/build-gradle.md` to explicitly state that task lists do not override the "add when first used" rule, and that skeleton layers should only add deps whose types are referenced by skeleton code.
**Guardrail status:** implemented

## 2026-07-07 — Tests deferred to a separate layer from their code

**Context:** Layer 0 (Skeleton) and Layer D (Controllers & DTOs) of `add-account-scaffold` change
**Mistake:** Placed the HelloController stub in Layer 0 but deferred its unit and integration tests to Layer D, following the tasks.md breakdown literally rather than applying the principle that each layer should be independently verifiable.
**Correction:** Tests must ship in the same layer as the code they test. Each layer commit should leave the system in a fully testable, green state — if you mock a lower layer, everything else should work.
**Root cause:** Followed the task list structure mechanically (tasks.md had tests under "D. Controllers & DTOs") instead of recognizing that tests are inseparable from their production code for layer-boundary purposes.
**Guardrail proposed:** Claude rule update in `.claude/rules/tests.md` — add guidance that tests always ship in the same layer/commit as the code they test.
**Guardrail status:** implemented
