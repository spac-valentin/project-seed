---
name: "OPSX: Apply"
description: Implement tasks from an OpenSpec change (Experimental)
category: Workflow
tags: [workflow, artifacts, experimental]
---

Implement tasks from an OpenSpec change.

**Input**: Optionally specify a change name (e.g., `/opsx:apply add-auth`). If omitted, check if it can be inferred from conversation context. If vague or ambiguous you MUST prompt for available changes.

**Steps**

1. **Select the change**

   If a name is provided, use it. Otherwise:
   - Infer from conversation context if the user mentioned a change
   - Auto-select if only one active change exists
   - If ambiguous, run `openspec list --json` to get available changes and use the **AskUserQuestion tool** to let the user select

   Always announce: "Using change: <name>" and how to override (e.g., `/opsx:apply <other>`).

2. **Check status to understand the schema**
   ```bash
   openspec status --change "<name>" --json
   ```
   Parse the JSON to understand:
   - `schemaName`: The workflow being used (e.g., "spec-driven")
   - `planningHome`, `changeRoot`, and `actionContext`: planning scope and edit constraints
   - Which artifact contains the tasks (typically "tasks" for spec-driven, check status for others)

3. **Get apply instructions**

   ```bash
   openspec instructions apply --change "<name>" --json
   ```

   This returns:
   - `contextFiles`: artifact ID -> array of concrete file paths (varies by schema)
   - Progress (total, complete, remaining)
   - Task list with status
   - Dynamic instruction based on current state

   **Handle states:**
   - If `state: "blocked"` (missing artifacts): show message, suggest using `/opsx:continue`
   - If `state: "all_done"`: congratulate, suggest archive
   - Otherwise: proceed to implementation

   **Workspace guard:** If status JSON reports `actionContext.mode: "workspace-planning"` and `allowedEditRoots` is empty, explain that full workspace apply is not supported in this slice. Treat linked repos and folders as read-only context, ask the user to select an affected area through an explicit implementation workflow, and STOP before editing files.

4. **Read context files**

   Read every file path listed under `contextFiles` from the apply instructions output.
   The files depend on the schema being used:
   - **spec-driven**: proposal, specs, design, tasks
   - Other schemas: follow the contextFiles from CLI output

5. **Show current progress**

   Display:
   - Schema being used
   - Progress: "N/M tasks complete"
   - Remaining tasks overview
   - Dynamic instruction from CLI

6. **Implement layer-by-layer (following .claude/skills/implement/skill.md protocol)**

   Tasks are structured in layers (0/Skeleton → A → B → C → D → E). Implement
   one complete layer at a time, then stop for review.

   **For each layer section in tasks.md:**

   a. **Implement all tasks in the layer**
      - Show which layer is being worked on
      - Make the code changes required for every task in that layer
      - Keep changes minimal and focused within the layer boundary

   b. **Lint & test**
      - Run `./gradlew spotlessApply`
      - Run `scripts/lint.sh` — fix any violations until green
      - Run `./gradlew check` for the affected module (skip for layer 0/Skeleton)
      - If lint/tests fail, fix without asking — re-run until green

   c. **Mark tasks complete**
      - Update checkboxes: `- [ ]` → `- [x]` for all completed tasks in the layer

   d. **STOP — present for review**

      ```
      ## Layer [0/A/B/C/D/E] complete: <one-line summary>

      **Change:** <change-name>
      **Progress:** N/M tasks complete (layers done: 0, A | remaining: B, C, D)

      ### Files changed
      - [list with one-line purpose]

      ### Tests added (if any)
      - [list with brief description]

      Say **"commit"** to proceed, or tell me what to adjust.
      ```

   e. **On user confirmation ("commit", "lgtm", etc.)**
      - Commit with conventional-commits message:
        ```
        feat(<scope>): <layer-description>

        <2-3 line body>
        ```
      - Proceed to next layer

   f. **On user correction**
      - Follow the **correction protocol** from `.claude/skills/implement/skill.md`:
        1. Fix the code
        2. Assess rollback impact on prior layers → inform user
        3. Log to `docs/corrections-log.md`
        4. Save feedback memory
        5. Check for repeat offense → escalate if 2nd occurrence
        6. Propose guardrail (hardest enforceable)
        7. If guardrail confirmed → implement & commit separately
        8. Re-lint, re-test, re-present for review

   **Pause additionally if:**
   - Task is unclear → ask for clarification
   - Implementation reveals a design issue → suggest updating artifacts
   - Error or blocker encountered → report and wait for guidance
   - User interrupts

7. **On completion or pause, show status**

   Display:
   - Layers completed this session
   - Overall progress: "N/M tasks complete"
   - If all done: suggest archive
   - If paused: explain why and wait for guidance

**Output On Completion**

```
## Implementation Complete

**Change:** <change-name>
**Schema:** <schema-name>
**Progress:** all tasks complete ✓

### Layers completed
- [x] 0. Skeleton — <commit hash>
- [x] A. Domain model — <commit hash>
- [x] B. Persistence & messaging — <commit hash>
- [x] C. Services — <commit hash>
- [x] D. Controllers & DTOs — <commit hash>
- [x] E. Cross-cutting — <commit hash>

All tasks complete! You can archive this change with `/opsx:archive`.
```

**Output On Pause (Issue Encountered)**

```
## Implementation Paused

**Change:** <change-name>
**Schema:** <schema-name>
**Progress:** Layers 0, A, B committed | paused at Layer C

### Issue Encountered
<description of the issue>

**Options:**
1. <option 1>
2. <option 2>
3. Other approach

What would you like to do?
```

**Guardrails**
- Implement one full layer, then STOP — never cross a layer boundary without review
- Always read context files before starting (from the apply instructions output)
- Always run lint + tests before presenting for review — never present broken code
- If task is ambiguous, pause and ask before implementing
- If implementation reveals issues, pause and suggest artifact updates
- Keep code changes scoped to the current layer
- Update task checkboxes after the user confirms (not before review)
- Pause on errors, blockers, or unclear requirements — don't guess
- Use contextFiles from CLI output, don't assume specific file names
- On correction: follow the full correction protocol (log, memory, guardrail)

**Fluid Workflow Integration**

This skill supports the "actions on a change" model:

- **Can be invoked anytime**: Before all artifacts are done (if tasks exist), after partial implementation, interleaved with other actions
- **Allows artifact updates**: If implementation reveals design issues, suggest updating artifacts - not phase-locked, work fluidly
- **Resumable**: If you stop mid-change, re-invoking picks up at the next uncommitted layer
