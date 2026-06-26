---
title: "Project Wiki"
type: "index"
status: "active"
last_commit: "715aee6ea535db2e630c399586b59f9f43ef7a1b"
updated_at: "2026-06-26"
---

# project-seed Wiki

A starter mono-repo for Java 25 + Spring Boot 4.1 microservices using a pragmatic vertical-slice architecture
with a pure domain model. **As of this ingest, the repo contains no application code yet** — it is entirely
scaffolding, conventions, and a fully-planned (not-yet-implemented) first service, `account-service`.

Start with [AGENTS.md](../AGENTS.md) (the canonical guide for humans and AI agents) and
[docs/conventions/CONVENTIONS.md](../docs/conventions/CONVENTIONS.md).

## Features

- [[repo-scaffolding]] — `scripts/new-service.sh`, the `new-service`/`deploy-local` skills, shared modules, Helm/CI conventions (all currently empty/templated)
- [[build-quality-tooling]] — Gradle setup, Spotless/Checkstyle/ArchUnit, `scripts/lint.sh`, the Nix dev shell
- [[gem-agent-system]] — the `gem-*` subagent roster and the context-envelope/output contract they share
- [[openspec-workflow]] — the spec-driven change process (`opsx:*` skills) governing how features get planned and sequenced
- [[account-service-plan]] — the 13-change build order for `account-service`, the first (planned, unimplemented) service

## Concepts

- [[vertical-slice-architecture]] — ADR-0002: feature packages over layers, pure domain, outbound ports
- [[coding-conventions]] — naming, immutability, dates, DI, logging, testing, Gradle, git workflow rules
- [[banking-ledger-design]] — the account-service domain model: ledger, idempotency, outbox, overdraft interest, reconciliation

## Notes

- [[account-service-deferred]] — what's explicitly out of v1 scope for account-service, and the trigger to revisit each

## Coverage notes

This is a from-scratch (first) ingest. Coverage is broad rather than deep, matching the repo's current state:
docs, rules, scripts, and OpenSpec planning artifacts are fully read; no Java source exists to document. The
`.claude/agents/*.agent.md` files and the `openspec/changes/add-*` proposal/design/tasks files were each
sampled (headers + key sections) rather than read in full — re-read individual ones directly if you need exact
task-list wording.
