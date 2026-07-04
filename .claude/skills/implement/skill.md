---
name: implement
description: >
  Guided implementation loop: skeleton first, then layer-by-layer, with human
  review gates and lint-checked commits between each phase. Use when the user
  says "implement this spec", "build this feature step by step", "scaffold then
  implement", or invokes /implement. Requires a spec or feature description as
  input.
---

# Implement — Skeleton-first, layer-by-layer harness

Implement a feature from a spec in reviewable increments. Each phase produces
a commit only after lint passes and the user confirms.

## Input

The user provides a spec — either inline text, a file path, or a reference to
an openspec change. Parse it to understand:
- What domain entities / value objects are needed
- What features / use-cases exist
- What outbound ports are required
- What endpoints or event handlers to expose

---

## Phase 0 — Spec checklist

Before writing any code, extract a **requirements checklist** from the spec and present it to the user:

```markdown
## Requirements extracted from spec

- [ ] R1: <requirement — one sentence>
- [ ] R2: <requirement>
- [ ] R3: ...
```

Ask: "Is this complete? Anything missing or mis-stated?"

Once confirmed, track this checklist throughout the implementation. After each layer commit, update the status:

```markdown
- [x] R1: Order entity with amount, status, timestamps — ✓ Layer A
- [x] R2: POST /api/v1/orders endpoint — ✓ Layer D
- [ ] R3: Publish OrderCreated event — pending Layer B
```

Present the updated checklist at each review gate so both you and the user can see what's done and what remains. If a requirement turns out to be un-implementable or needs clarification, flag it immediately rather than skipping silently.

---

## Phase 1 — Skeleton

Generate the structural scaffolding with NO business logic:

1. **Domain model** (`model/`): entity and value-object classes with fields, constructors, getters. No behavior methods beyond simple accessors.
2. **Outbound ports** (`port/`): interfaces with method signatures. Javadoc on each method describing the contract.
3. **Feature packages**: controller, service, request/response records, mapper interface — all with method stubs containing `// TODO: implement in Phase 2 — <brief description>`.
4. **Config** (`config/`): `@Configuration` class wiring beans (can reference not-yet-implemented classes).
5. **Exception classes** if the spec implies specific error cases.

### What "skeleton" means concretely

```java
// Feature service — skeleton
public class CreateOrderService {
    private final InventoryPort inventoryPort;
    private final OrderRepositoryPort orderRepository;

    public CreateOrderService(InventoryPort inventoryPort, OrderRepositoryPort orderRepository) {
        this.inventoryPort = inventoryPort;
        this.orderRepository = orderRepository;
    }

    public Order execute(CreateOrderCommand command) {
        // TODO: implement in Phase 2 — validate inventory, create order, publish event
        throw new UnsupportedOperationException("Not yet implemented");
    }
}
```

### After generating the skeleton:

1. Run `./gradlew spotlessApply` to format.
2. Run `scripts/lint.sh` — fix any violations.
3. **STOP and present the skeleton to the user for review.**

Say:
> Skeleton complete. Here's what was created:
> - [list of files with one-line purpose]
>
> Review the structure. When you're happy, say **"commit"** and I'll lock it in.
> If you want changes, tell me what to adjust.

### On user confirmation ("commit", "looks good", "lgtm", etc.):

Commit with a message following this pattern:
```
feat(<scope>): scaffold <feature-name> skeleton

Adds structural scaffolding for <feature>:
- domain model (entities, value objects)
- outbound port interfaces
- controller/service/DTO stubs
- configuration wiring

Business logic deferred to follow-up commits.
```

---

## Phase 2 — Layer-by-layer implementation

Implement in this order (each layer is one review cycle):

### Layer A: Domain model behavior
- Add business methods, validation, domain events to entities/VOs.
- Unit-test the domain model (no Spring context needed).

### Layer B: Outbound port implementations
- JPA entities + Spring Data repositories in `persistence/`.
- Pub/Sub adapters in `messaging/` (if applicable).
- Integration tests for persistence (use `@DataJpaTest` or testcontainers).

### Layer C: Feature services (business logic)
- Replace TODO stubs with real logic.
- Unit-test services (mock ports).

### Layer D: Controllers & DTOs
- Wire up endpoints, finalize request/response records, mappers.
- Integration tests (`@WebMvcTest` or full `@SpringBootTest`).

### Layer E: Cross-cutting concerns (if needed)
- Exception handlers, observability, caching, etc.

### For EACH layer:

1. Implement the layer.
2. Run `./gradlew spotlessApply`.
3. Run `scripts/lint.sh` — fix violations.
4. Run `./gradlew check` for the affected module (tests + coverage).
5. **STOP and present changes for review.**

Say:
> Layer [A/B/C/D/E] complete: <one-line summary>.
> Files changed: [list]
> Tests added: [list with brief description]
>
> Say **"commit"** to proceed, or tell me what to adjust.

### On user confirmation:

Commit with a conventional-commits message:
```
feat(<scope>): implement <layer-description>

<2-3 line body explaining what was added and why>
```

Examples:
- `feat(order): implement domain model behavior and validation`
- `feat(order): add JPA persistence adapter for OrderRepository`
- `feat(order): implement CreateOrderService business logic`
- `feat(order): wire up POST /api/v1/orders endpoint`

Then proceed to the next layer.

---

## Handling failures

- **Lint fails**: fix the violations, do NOT ask the user to fix them. Re-run lint until green.
- **Tests fail**: investigate and fix. If the fix changes the design, explain to the user before committing.
- **User requests changes**: see [Correction protocol](#correction-protocol) below.

---

## Correction protocol

When the user corrects your output at any review gate, you MUST:

### Step 1 — Fix the code

Apply the correction, re-lint, re-test.

### Step 2 — Record the lesson

Append an entry to `docs/corrections-log.md` (create if it doesn't exist). Format:

```markdown
## YYYY-MM-DD — <short title>

**Context:** <which phase/layer, what feature>
**Mistake:** <what you did wrong — be specific, name the file/pattern>
**Correction:** <what the user told you to do instead>
**Root cause:** <why you made this mistake — wrong assumption, missing context, pattern misapplied>
**Guardrail proposed:** <what automated check would catch this in the future — see step 3>
**Guardrail status:** proposed | implemented | declined
```

### Step 3 — Propose a guardrail

For each correction, propose the **hardest enforceable guardrail** from this hierarchy (prefer higher):

| Priority | Guardrail type | Example |
|----------|---------------|---------|
| 1 (hardest) | **ArchUnit test** | "Services must not import from `persistence.*`" |
| 2 | **Checkstyle / custom rule** | "DTOs must not use `@Entity`" |
| 3 | **Spotless / formatting rule** | Enforce import ordering |
| 4 | **Build Health / dependency rule** | Module X must not depend on module Y |
| 5 | **Claude rule file** (`.claude/rules/`) | Soft guardrail for AI agents |
| 6 (softest) | **Convention doc update** | Update CONVENTIONS.md |

Present the guardrail to the user:

> **Lesson learned.** Logged to `docs/corrections-log.md`.
>
> **Proposed guardrail:** [description]
> **Type:** [ArchUnit test / Checkstyle rule / Claude rule / etc.]
> **Enforcement:** [where it would live, how it runs]
>
> Want me to implement this guardrail now, or defer it?

### Step 4 — Implement if confirmed

- **ArchUnit**: add to the service's `src/archTest/java/` — follows existing `ConventionArchTest` patterns.
- **Checkstyle**: add rule to `config/checkstyle/`.
- **Claude rule**: add or update a file in `.claude/rules/`.
- **Convention doc**: update `docs/conventions/CONVENTIONS.md`.

Commit the guardrail separately:
```
chore(<scope>): add guardrail — <what it prevents>

Prompted by correction during <feature> implementation.
See docs/corrections-log.md for context.
```

### Step 5 — Save as agent memory

After logging the correction, also save a `feedback` memory to `~/.claude/projects/<project>/memory/` so the lesson persists across sessions. Use the standard memory frontmatter:

```markdown
---
name: correction-<short-slug>
description: <one-line — specific enough to match future similar situations>
metadata:
  type: feedback
---

<Rule statement>
**Why:** <what went wrong>
**How to apply:** <when this kicks in>
```

This ensures the correction is applied even if the user starts a fresh conversation without re-reading the corrections log.

### Step 6 — Graduation pipeline (soft → hard)

Check `docs/corrections-log.md` for **repeat offenses** — if the same category of mistake appears twice (same root cause or same violated principle):

1. The soft guardrail (Claude rule / convention doc) has **failed to prevent recurrence**.
2. **Automatically escalate**: propose promoting it to the next-harder level in the hierarchy.
3. Mark the original entry's status as `escalated → <new guardrail type>`.

Example:
- First offense: "Don't put validation in controllers" → added `.claude/rules/controllers.md` note.
- Second offense (same pattern): → escalate to ArchUnit test that statically enforces it.

Present the escalation:

> **Repeat pattern detected.** This is the 2nd time `<category>` was corrected.
> The existing `.claude/rules/` guardrail didn't prevent it.
>
> **Proposing escalation:** promote to ArchUnit test `<description>`.
> This will fail the build if violated. Implement now?

---

### Step 7 — Rollback assessment

If a correction at the current layer **invalidates work from a previous layer** (e.g., changing a domain model contract breaks the persistence adapter committed in Layer B):

1. **State it explicitly**: "This correction means Layer B's persistence adapter also needs to change."
2. **Offer options**:
   - **(a) Fix-up commit**: add a new commit that patches the earlier layer (preserves git history, easier to review).
   - **(b) Interactive rebase**: squash the fix into the original layer commit (cleaner history, harder to review).
   - **(c) Revert and redo**: if the damage is extensive, revert back to the last good commit and re-implement.
3. **Recommend (a)** by default — it's safest and most transparent.
4. Never silently patch an earlier layer without telling the user.

---

### Examples of corrections → guardrails

| Correction | Guardrail |
|-----------|-----------|
| "Don't put validation logic in the controller" | ArchUnit: `classes in ..controller.. should not call methods on classes in ..model.. that are named 'validate*'` |
| "Use `record` for DTOs, not classes" | ArchUnit: `classes in ..feature packages.. that have names matching '*Request' or '*Response' should be records` |
| "Don't add Spring annotations to domain model" | ArchUnit: already exists — but if missed, strengthen the rule |
| "The mapper should handle null safely" | Unit test added to mapper test suite + Claude rule noting the pattern |
| "Don't expose internal IDs in the API response" | Claude rule in `.claude/rules/controllers.md` + code review checklist item |
| "Use constructor injection, not field injection" | Checkstyle rule banning `@Autowired` on fields (already covered, but add ArchUnit too) |

---

## Summary of the loop

```
Phase 0: extract spec → requirements checklist → confirm with user

for each phase in [skeleton, layer-A, layer-B, layer-C, layer-D, layer-E]:
    1. generate/implement code
    2. format (spotlessApply)
    3. lint (scripts/lint.sh) — fix until green
    4. test (if applicable) — fix until green
    5. update requirements checklist (mark completed items)
    6. present diff + checklist to user → WAIT
    7. on confirmation → commit → next phase
    8. on correction:
       a. fix the code
       b. assess rollback impact on prior layers → inform user
       c. log to docs/corrections-log.md
       d. save feedback memory (cross-session persistence)
       e. check for repeat offense → escalate if 2nd occurrence
       f. propose guardrail (hardest enforceable)
       g. if guardrail confirmed → implement & commit separately
       h. re-lint, re-test, re-present → go to step 6
```
