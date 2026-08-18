# NFR Review for GitHub Copilot

Three ways to run the non-functional-requirement review in Copilot. They share the same reference files (`references/dimensions.md`, `references/archetypes.md`, `assets/report-template.md`), so pick based on how you want it to trigger — you don't maintain the content twice.

## What's here

```
.github/
├── agents/
│   └── nfr-review.agent.md          # Custom agent — @-invocable specialist reviewer
├── skills/
│   └── nfr-review/
│       ├── SKILL.md                 # Agent skill — auto-discovered, just-in-time
│       ├── references/
│       │   ├── dimensions.md        # the 10-dimension catalog (shared)
│       │   └── archetypes.md        # change-type → dimension routing (shared)
│       └── assets/
│           └── report-template.md   # output structure (shared)
└── copilot-instructions.md          # Ambient nudge — merge into your existing file
```

## Which one to use

| | Custom agent (`.agent.md`) | Agent skill (`SKILL.md`) | Instructions snippet |
|---|---|---|---|
| Invocation | `@NFR Review`, or auto-selected by the cloud agent | Auto-loaded when the task matches the description | Always on, every request |
| Context | Own isolated context window | Folded into the current session | Folded into the current session |
| Best for | Deliberate review of a PR, design doc, or pre-launch change | Ambient "do the NFR work while implementing" | A baseline reminder across the whole repo |
| Tool scope | Locked to `read`, `search`, `github/*` (no edits) | Inherits the session's tools | n/a |
| Isolation from author bias | High — separate context catches what the implementer rationalized | Low — same context that wrote the code | Low |

Most teams want the **custom agent** for explicit reviews plus the **instructions snippet** for the ambient baseline. The agent skill is redundant if you have the instructions snippet, but useful if you're on a surface where skills auto-discover and you'd rather not touch `copilot-instructions.md`.

## Install

**Custom agent** — commit `.github/agents/nfr-review.agent.md` to your repo. It becomes available as `@NFR Review` in Copilot Chat, the cloud agent, and the CLI. Org-wide: put the same file in your org's `.github` or `.github-private` repository. In VS Code you can also keep it in your user profile. The filename minus `.agent.md` is the dedup key, so a repo-level copy overrides an org-level one.

**Agent skill** — commit the `.github/skills/nfr-review/` folder. Skill auto-discovery paths differ across Copilot CLI, cloud agent, and the IDEs, so confirm the expected location for your surface against the "Add agent skills" docs before relying on it. The `SKILL.md` frontmatter (name + description) is already in Copilot's format.

**Instructions** — merge the block in `copilot-instructions.md` into your repo's existing `.github/copilot-instructions.md` (create it if you don't have one).

## Notes on the conversion

- The custom agent's prompt body is ~8.8k characters, well under Copilot's 30,000-character limit. The full dimension catalog is *not* inlined — the agent reads it from `references/dimensions.md` at runtime via its `search`/`read` tools, which keeps the prompt lean and means the catalog is edited in one place.
- The agent is deliberately **read-only** (`tools: ["read", "search", "github/*"]`) so it can't modify code during a review. To let it also run live `rg`/`grep` probes and `EXPLAIN`-style checks, add `execute` to the tools list. To let it apply fixes, add `edit`.
- Auto-selection is on by default (the cloud agent may pick this agent based on task context). To make it manual-only, add `disable-model-invocation: true` to the frontmatter.
- The custom agent works in both VS Code and github.com because `target` is left unset (defaults to both).
