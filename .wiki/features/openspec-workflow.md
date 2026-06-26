---
title: "OpenSpec Workflow"
type: "feature"
status: "active"
source_paths:
  - "openspec/config.yaml"
  - ".claude/skills/openspec-explore/SKILL.md"
  - ".claude/skills/openspec-propose/SKILL.md"
  - ".claude/skills/openspec-apply-change/SKILL.md"
  - ".claude/skills/openspec-sync-specs/SKILL.md"
  - ".claude/skills/openspec-archive-change/SKILL.md"
  - ".claude/commands/opsx/"
updated_at: "2026-06-26"
---

# OpenSpec Workflow

Spec-driven change process (`schema: spec-driven` in
[openspec/config.yaml](../../openspec/config.yaml)), backed by the `@fission-ai/openspec` CLI (installed by
[shell.nix](../../shell.nix), see [[build-quality-tooling]]). Drives the
[[account-service-plan|account-service build plan]] today; the rules in `config.yaml` are general and would
apply to any future service added to the repo.

## Lifecycle skills (`opsx:*` / `.claude/skills/openspec-*`)

1. **explore** — thinking-partner mode for investigating a problem before committing to a change shape.
2. **propose** — generates a complete change in one step: `.openspec.yaml` + `proposal.md` + `design.md` +
   `tasks.md` + `specs/<capability>/spec.md` per touched capability.
3. **apply** — implements tasks from an existing change (this is where actual code would start landing for
   [[account-service-plan]]).
4. **sync-specs** — folds a change's delta specs into the main `openspec/specs/` tree without archiving.
5. **archive** — finalizes a completed, merged change: moves it under `openspec/changes/archive/` and syncs its
   deltas into `openspec/specs/`.

## Rules baked into `openspec/config.yaml`

- **Every change delivers value**: one user/operator-visible capability, or a named prerequisite that unblocks a
  specific follow-up feature. Never both in one change. Each proposal opens with one sentence naming the value
  delivered.
- **"Make the change easy, then make the easy change"**: infra a feature needs (persistence, idempotency,
  outbox, locking, a shared primitive) ships first as its own prerequisite change; the feature change lists it
  under "Impact > Depends on" and is never opened while the prerequisite is still unmerged. This is why
  `add-account-scaffold` and `add-list-accounts` exist as separate changes from `add-open-account` — see
  [[account-service-plan]].
- **Capability evolution**: each change's `specs/<capability>/spec.md` is a delta — `## ADDED Requirements` for
  net-new, `## MODIFIED Requirements` only when literally extending prior text. Requirements use a SHALL/MUST
  normative sentence; scenarios use WHEN/THEN; both happy path and rejection paths (with error codes) must be
  covered.
- **Standard artifact set** per change: `.openspec.yaml`, `proposal.md`, `design.md` (must include "Non-Goals"
  and "Risks / Trade-offs"), `tasks.md` (tasks completable in <2h each, ending with "Build & verify" and
  "OpenSpec finalization" sections), `specs/<capability>/spec.md`.

## Reference layout

`openspec/changes/_superseded/add-account-service/` is the large pre-split proposal kept around only for
diffing against the split changes (see [[banking-ledger-design]]). `openspec/changes/add-account-scaffold/` is
the canonical example of a prerequisite change. `openspec/notes/` holds free-form exploration output that
hasn't (yet, or won't) become a formal change — see [[account-service-deferred]].
