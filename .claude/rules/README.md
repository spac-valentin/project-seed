# Rules index

File-based, pattern-matched rules extracted from the docs that AI agents and humans are required to read in this repo: [AGENTS.md](../../AGENTS.md), [CLAUDE.md](../../CLAUDE.md), [README.md](../../README.md), [docs/conventions/CONVENTIONS.md](../../docs/conventions/CONVENTIONS.md), [docs/conventions/CODING.md](../../docs/conventions/CODING.md), [docs/AGENT-PROTOCOL.md](../../docs/AGENT-PROTOCOL.md), and the [ADRs](../../docs/adr/).

Each file below has frontmatter with a `globs` list — apply its rules when creating or editing a file that matches one of those globs.

| Rule file | Globs |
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

These rules are a derived, file-scoped index for quick lookup. The source docs above remain authoritative — if a rule here looks stale, re-check the source and update both.
