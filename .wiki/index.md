---
title: "Project Wiki"
type: "index"
status: "active"
last_commit: "4445dcd17b8abadccf0137cf373ef99342f9f2d5"
updated_at: "2026-06-26"
---

# project-seed Wiki

A starter mono-repo for Java 25 + Spring Boot 4.1 microservices using a pragmatic vertical-slice architecture
with a pure domain model. `account-service` is the first real service: a working `GET /api/v1/hello` endpoint
plus a Helm chart, verified end-to-end on a local Kubernetes cluster. The rest of the planned account/ledger
domain ([[account-service-plan]]) is still scaffolding, conventions, and unimplemented OpenSpec changes.

Start with [AGENTS.md](../AGENTS.md) (the canonical guide for humans and AI agents) and
[docs/conventions/CONVENTIONS.md](../docs/conventions/CONVENTIONS.md).

## Features

- [[account-service-hello-endpoint]] — the implemented Hello endpoint + Helm chart, the first real code in the repo
- [[repo-scaffolding]] — `scripts/new-service.sh`, the `new-service`/`deploy-local` skills, shared modules, Helm/CI conventions
- [[build-quality-tooling]] — Gradle setup, Spotless/Checkstyle/ArchUnit, Jib, `scripts/lint.sh`, the Nix dev shell
- [[gem-agent-system]] — the `gem-*` subagent roster and the context-envelope/output contract they share
- [[openspec-workflow]] — the spec-driven change process (`opsx:*` skills) governing how features get planned and sequenced
- [[account-service-plan]] — the 13-change build order for `account-service`; change #1 is implemented, #2–13 are planning-only

## Concepts

- [[vertical-slice-architecture]] — ADR-0002: feature packages over layers, pure domain, outbound ports
- [[coding-conventions]] — naming, immutability, dates, DI, logging, testing, Gradle, git workflow rules
- [[banking-ledger-design]] — the account-service domain model: ledger, idempotency, outbox, overdraft interest, reconciliation

## Bug fixes

- [[scaffold-tooling-fixes]] — ArchUnit/Checkstyle/buildHealth/Jib/controllers.md issues that surfaced the first time real code ran through previously-untested shared tooling

## Notes

- [[account-service-deferred]] — what's explicitly out of v1 scope for account-service, and the trigger to revisit each

## Coverage notes

This ingest covers the `add-account-scaffold` change landing (commit `4445dcd`, diffed against the prior
checkpoint `715aee6`): the new `account-service/` module, `helm/account-service/` chart, and the shared-tooling
fixes it required. A retro distilling every decision made during that implementation, with suggested process
improvements not yet acted on, lives at
[docs/retros/2026-06-26-add-account-scaffold.md](../docs/retros/2026-06-26-add-account-scaffold.md) — it was
**not yet committed** as of this ingest (the wiki only reads committed content at `HEAD`), so it isn't linked
from feature/concept pages as a primary source; re-check it directly, and re-ingest once it's committed.
