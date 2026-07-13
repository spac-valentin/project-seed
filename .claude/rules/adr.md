---
description: When an Architecture Decision Record is required and how to create one
paths:
  - "docs/adr/**/*.md"
  - "**/build.gradle"
  - "**/libs.versions.toml"
---

An ADR is required for:

- Adding or replacing a framework, library, or infrastructure component.
- Changing the architecture of a service or the overall system.
- Introducing a new communication pattern or protocol.
- Changing the testing strategy or build pipeline in a significant way.

Every ADR has exactly three sections: `## Context` (why the decision was needed), `## Decision` (what was decided), `## Consequences` (trade-offs, future constraints).

Use `adr new "<title>"` from inside the Nix shell (`nix-shell`) to create a numbered ADR in `docs/adr/`. The path is configured in `.adr-dir` and consumed by `adr-tools`.
