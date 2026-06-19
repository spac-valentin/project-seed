# Agent Protocol

> Describes the data shapes the `gem-*` subagents in [.claude/agents/](../.claude/agents/) expect when they are invoked. Read this before invoking any `gem-*` agent so the inputs match what the agent's workflow assumes.

## Context envelope

Each `gem-*` agent expects an active execution context referred to as the `context_envelope_snapshot`. It bundles the per-task inputs the agent needs to be self-contained.

```jsonc
{
  "plan_id": "string",                 // stable id for the overall plan
  "task_id": "string",                 // stable id for this task
  "task_definition": {                 // see below
    "objective": "string",
    "ac": ["acceptance criterion 1", "..."],
    "handoff": "string",
    "recommended_skills": ["new-service", "update-deps"],
    "exploration_mode": "scan | deep | audit | trace | question",
    "debugger_diagnosis": null         // set in bug-fix mode (see below)
  },
  "research_digest": {
    "relevant_files": ["src/.../X.java"],
    "tldr": "1-3 bullets"
  },
  "reuse_notes": [
    { "path": "src/.../Y.java", "trust": "high | medium | low", "why": "string" }
  ]
}
```

### Bug-fix mode

If `task_definition.debugger_diagnosis` is non-null it must contain:

```jsonc
{
  "root_cause": "string",
  "target_files": ["string"],
  "fix_recommendations": ["string"],
  "implementation_handoff": "string"
}
```

The `gem-implementer` agent treats `implementation_handoff` as the authoritative work scope and refuses to proceed if any of the four fields is missing.

## Logs directory

Agent failure logs are written to `docs/plan/{plan_id}/logs/` (created on demand by the agent). Keep these out of the main docs tree — they're disposable.

## Output format

Every `gem-*` agent returns JSON only — see each agent's `<output_format>` block in `.claude/agents/`. Common fields:

| Field | Meaning |
|-------|---------|
| `status` | `completed`, `failed`, `in_progress`, `needs_revision` |
| `fail` | When failed/needs revision: `transient`, `fixable`, `needs_replan`, `escalate`, `flaky`, `regression`, `new_failure`, `platform_specific` |
| `learn` | Up to 5 short bullets the agent learned that the orchestrator can promote. |

## Skills & scripts referenced by agents

| Skill / script | Purpose |
|----------------|---------|
| `new-service` | Scaffold a microservice — see [.claude/skills/new-service/SKILL.md](../.claude/skills/new-service/SKILL.md) |
| `update-deps` | Refresh the version catalog — see [.claude/skills/update-deps/SKILL.md](../.claude/skills/update-deps/SKILL.md) |
| `scripts/lint.sh` | Spotless + Checkstyle + version check |
| `scripts/check-gradle-versions.sh` | Enforce that all versions live in `gradle/libs.versions.toml` |
