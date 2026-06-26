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
    "handoff": {                       // structured — fields depend on target agent type
      "do_not_reinvestigate": ["string"],  // already-confirmed facts; skip re-verifying
      "required_test_first": "string",     // TDD: write this test before implementation
      "target_files": ["string"],          // authoritative list of files to change
      "minimal_change": "string",          // constraint on scope
      "acceptance_checks": ["string"]      // shell commands or manual steps to verify done
    },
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
    // trust: high = verified matches the pattern in use; medium = similar but may need adaptation; low = tangentially related, verify before reusing
  ]
}
```

### `exploration_mode` values

| Value | Cost | What it does |
|-------|------|-------------|
| `scan` | Low | Keyword/pattern match, top N results, no relationship mapping (default when omitted) |
| `deep` | High | Full semantic + grep + relationship mapping |
| `audit` | Low–Medium | Inventory/checklist of what exists, no deep tracing |
| `trace` | Medium | Follow one specific call/data chain end-to-end |
| `question` | Low | Targeted lookup for a concrete factual question |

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
| `status` | `completed`, `failed`, `needs_revision` (`in_progress` is only valid in plan.yaml task tracking, not in agent JSON responses) |
| `fail` | When failed/needs_revision — see table below |
| `learn` | Up to 5 short bullets the orchestrator can merge into the context envelope's `research_digest` or `reuse_notes` for downstream tasks. |

### `fail` values

| Value | When to use |
|-------|-------------|
| `transient` | Intermittent tool/infra failure; retry expected to succeed |
| `fixable` | Deterministic failure with a diagnosable root cause; send to debugger |
| `needs_replan` | Original plan's scope/approach was wrong; requires replanning |
| `escalate` | Requires human decision; cannot proceed autonomously |
| `flaky` | Non-deterministic; succeeded at least once; mark and continue |
| `regression` | Broke existing passing behavior |
| `new_failure` | Previously untested code path now failing |
| `platform_specific` | Failure is environment-dependent; skip and log |

## Logs directory

Do not commit files under `docs/plan/{plan_id}/logs/` — they are disposable. `docs/plan/*/logs/` should be in `.gitignore`.

## Skills & scripts referenced by agents

Full skill list: see `.claude/skills/` — each subdirectory has a `SKILL.md`. Key skills:

| Skill / script | Purpose |
|----------------|---------|
| `new-service` | Scaffold a microservice — see [.claude/skills/new-service/SKILL.md](../.claude/skills/new-service/SKILL.md) |
| `update-deps` | Refresh the version catalog — see [.claude/skills/update-deps/SKILL.md](../.claude/skills/update-deps/SKILL.md) |
| `deploy-local` | Deploy to OrbStack via Helm — see [.claude/skills/deploy-local/SKILL.md](../.claude/skills/deploy-local/SKILL.md) |
| `git-wiki` | Build/query the local wiki — see [.claude/skills/git-wiki/SKILL.md](../.claude/skills/git-wiki/SKILL.md) |
| `opsx:apply` | Implement tasks from an OpenSpec change |
| `opsx:propose` | Create a new OpenSpec change |
| `opsx:explore` | Investigation/thinking mode |
| `opsx:archive` | Archive a completed change |
| `opsx:sync` | Sync delta specs to main specs |
| `scripts/lint.sh` | Spotless + Checkstyle + version check |
| `scripts/new-service.sh` | Scaffold a new Spring Boot service module |
