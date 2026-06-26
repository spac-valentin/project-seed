# Rules index

File-based, pattern-matched rules extracted from the docs that AI agents and humans are required to read in this repo: [AGENTS.md](../../AGENTS.md), [CLAUDE.md](../../CLAUDE.md), [README.md](../../README.md), [docs/conventions/CONVENTIONS.md](../../docs/conventions/CONVENTIONS.md), [docs/AGENT-PROTOCOL.md](../../docs/AGENT-PROTOCOL.md), and the [ADRs](../../docs/adr/).

Each file below has frontmatter with a `paths` list — Claude Code loads its rules automatically when it reads a file matching one of those globs.

| Rule file | Paths |
|-----------|-------|
| [java-general.md](java-general.md) | `**/*.java` |
| [domain-model.md](domain-model.md) | `**/model/**/*.java` |
| [outbound-ports.md](outbound-ports.md) | `**/port/**/*.java` |
| [persistence-adapters.md](persistence-adapters.md) | `**/persistence/**/*.java` |
| [messaging-adapters.md](messaging-adapters.md) | `**/messaging/**/*.java` |
| [controllers.md](controllers.md) | `**/*Controller.java` |
| [services.md](services.md) | `**/*Service.java` |
| [mappers-dtos.md](mappers-dtos.md) | `**/*Mapper.java`, `**/*Request.java`, `**/*Response.java` |
| [tests.md](tests.md) | `**/src/test/**/*.java` |
| [build-gradle.md](build-gradle.md) | `**/build.gradle`, `**/libs.versions.toml` |
| [shared-modules.md](shared-modules.md) | `shared/**` |
| [helm-charts.md](helm-charts.md) | `helm/**` |
| [adr.md](adr.md) | `docs/adr/**/*.md` |
| [git-workflow.md](git-workflow.md) | `**/COMMIT_EDITMSG`, `**/.githooks/**` |
| [config.md](config.md) | `**/config/**/*.java` |
| [exceptions.md](exceptions.md) | `**/exception/**/*.java`, `**/*ControllerAdvice.java`, `**/*Exception.java` |

These rules are a derived, file-scoped index for quick lookup. The source docs above remain authoritative — if a rule here conflicts with a source doc, the source doc wins; update the rule file immediately.

> **Note:** `git-workflow.md` auto-loads only when Claude reads `COMMIT_EDITMSG` or `.githooks/**` files. Consult it manually before running `git commit`.
