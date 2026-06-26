---
description: Branch naming and commit message conventions
paths:
  - "**/COMMIT_EDITMSG"
  - "**/.githooks/**"
---

> These rules apply whenever you create a git commit, regardless of whether this file was auto-loaded. Consult before running `git commit`.

- Branch naming: `<username>/<task-id>` (e.g. `vspac/SEED-42`). Small, focused PRs — one concern per PR.
- Merge strategy: prefer squash merge for feature PRs (keeps main linear). Use rebase + merge only when commit history is intentionally structured and each commit should remain individually revert-able.
- Commit messages follow [Conventional Commits](https://www.conventionalcommits.org/), enforced by the `commit-msg` hook (`./gradlew installGitHooks`):
  ```
  <type>(<optional scope>): <description>

  [optional body]

  [optional footer(s)]
  ```
  Example:
  ```
  feat(orders): add order creation endpoint

  Introduces POST /api/v1/orders with idempotent order creation.
  ```
- Allowed types: `feat`, `fix`, `docs`, `style`, `refactor`, `test`, `chore`, `ci`, `perf`, `build`.
