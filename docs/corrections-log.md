# Corrections Log

Mistakes made by AI agents during implementation, with lessons learned and guardrails proposed/implemented. Each entry links a specific correction to an automated check that prevents recurrence.

See the guardrail hierarchy in [.claude/skills/implement/skill.md](../.claude/skills/implement/skill.md#correction-protocol).

---

<!-- Entries below, newest first -->

## 2026-07-07 — Tests deferred to a separate layer from their code

**Context:** Layer 0 (Skeleton) and Layer D (Controllers & DTOs) of `add-account-scaffold` change
**Mistake:** Placed the HelloController stub in Layer 0 but deferred its unit and integration tests to Layer D, following the tasks.md breakdown literally rather than applying the principle that each layer should be independently verifiable.
**Correction:** Tests must ship in the same layer as the code they test. Each layer commit should leave the system in a fully testable, green state — if you mock a lower layer, everything else should work.
**Root cause:** Followed the task list structure mechanically (tasks.md had tests under "D. Controllers & DTOs") instead of recognizing that tests are inseparable from their production code for layer-boundary purposes.
**Guardrail proposed:** Claude rule update in `.claude/rules/tests.md` — add guidance that tests always ship in the same layer/commit as the code they test.
**Guardrail status:** implemented
