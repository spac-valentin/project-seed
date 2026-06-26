---
title: "gem-* Subagent System"
type: "feature"
status: "active"
source_paths:
  - ".claude/agents/"
  - "docs/AGENT-PROTOCOL.md"
updated_at: "2026-06-26"
---

# gem-* Subagent System

[docs/AGENT-PROTOCOL.md](../../docs/AGENT-PROTOCOL.md) defines the data contract that the `gem-*` agents under
[.claude/agents/](../../.claude/agents/) expect, independent of this repo's domain (it's a generic
orchestration layer, reused across whatever the repo happens to be building — currently
[[account-service-plan|account-service]]).

## Context envelope

Each `gem-*` agent expects a `context_envelope_snapshot`: `plan_id`, `task_id`, a `task_definition` (`objective`,
`ac` acceptance criteria, `handoff`, `recommended_skills`, `exploration_mode: scan|deep|audit|trace|question`,
optional `debugger_diagnosis`), a `research_digest` (`relevant_files`, `tldr`), and `reuse_notes` (file + trust
level + why). In bug-fix mode, `debugger_diagnosis` must carry `root_cause`, `target_files`,
`fix_recommendations`, and `implementation_handoff` — `gem-implementer` refuses to proceed if any are missing.

## Agent roster

| Agent | Role |
|---|---|
| `gem-orchestrator` | Team lead — orchestrates planning, implementation, verification |
| `gem-planner` | DAG-based execution plans: task decomposition, wave scheduling, risk analysis |
| `gem-researcher` | Codebase exploration with cost-controlled modes |
| `gem-implementer` / `gem-implementer-mobile` | TDD implementation (web / React Native, Expo, Flutter) — never reviews own work |
| `gem-reviewer` | Security auditing, OWASP scanning, PRD compliance |
| `gem-critic` | Challenges assumptions, finds edge cases, spots over-engineering |
| `gem-debugger` | Root-cause analysis, stack-trace diagnosis, regression bisection |
| `gem-code-simplifier` | Refactoring — dead code removal, complexity reduction |
| `gem-designer` / `gem-designer-mobile` | UI/UX, design systems, HIG/Material Design |
| `gem-browser-tester` / `gem-mobile-tester` | E2E testing (browser / Detox, Maestro, simulators) |
| `gem-devops` | Infra deployment, CI/CD, container management |
| `gem-documentation-writer` | READMEs, API docs, diagrams |
| `gem-skill-creator` | Extracts high-confidence learnings into new skill files |

## Output contract

Every agent returns JSON only (each agent file has its own `<output_format>` block). Common fields: `status`
(`completed`/`failed`/`in_progress`/`needs_revision`), `fail` (`transient`/`fixable`/`needs_replan`/`escalate`/
`flaky`/`regression`/`new_failure`/`platform_specific`), `learn` (up to 5 bullets the orchestrator can promote
into shared knowledge). Failure logs go to `docs/plan/{plan_id}/logs/` (disposable, created on demand).

This system is orthogonal to the [[openspec-workflow|OpenSpec workflow]] — OpenSpec governs *what* to build and
in what order; the gem-* agents are one possible way to *execute* a task once it's defined.
