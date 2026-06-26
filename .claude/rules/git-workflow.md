---
description: Branch naming and commit message conventions
paths:
  - "**/COMMIT_EDITMSG"
  - "**/.githooks/**"
---

- Branch naming: `<username>/<task-id>` (e.g. `vspac/SEED-42`). Small, focused PRs — one concern per PR. Squash, or rebase + merge.
- Commit messages follow [Conventional Commits](https://www.conventionalcommits.org/), enforced by the `commit-msg` hook (`./gradlew installGitHooks`):
  ```
  <type>(<optional scope>): <description>

  [optional body]

  [optional footer(s)]
  ```
- Allowed types: `feat`, `fix`, `docs`, `style`, `refactor`, `test`, `chore`, `ci`, `perf`, `build`.
