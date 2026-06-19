# 2. Pragmatic vertical-slice architecture with a pure domain model

Date: 2026-06-19

## Status

Accepted — supersedes the original hexagonal (Ports & Adapters) structure.

## Context

We need an architecture that:

1. Keeps domain logic framework-free and independently testable.
2. Minimizes the number of files a single feature touches, so PRs stay small and reviewable.
3. Is easy for AI coding agents to navigate — fewer context hops, predictable file locations.
4. Avoids ceremony that does not pay for itself (inbound port interfaces, deep package hierarchies, redundant mapper layers).

Full hexagonal architecture delivers strong domain isolation but requires 7+ files per feature (inbound port, domain service, outbound port, controller, DTO, mapper, config). This conflicts with our goal of small, focused PRs and increases the context an AI agent needs to load to understand a single flow.

## Decision

We adopt a **vertical-slice** package layout organized by feature, while keeping the two most valuable ideas from hexagonal:

- **Pure domain model** — `model/` has no Spring or JPA annotations, enforced by ArchUnit.
- **Outbound ports** — external dependencies (persistence, messaging, external APIs) are accessed through interfaces so the domain stays testable and swappable.

We **drop**:

- **Inbound port interfaces** — controllers call services directly. An extra interface is only justified when multiple inbound adapters invoke the same use-case.
- **Layer-based package structure** — replaced by feature packages.
- **Adapter isolation rule** — within a feature, the controller and the repository implementation live side by side.

## Consequences

- PRs for a feature typically touch 2–4 files in one package — easier to review.
- AI agents find all related code in one place — fewer file reads to understand a flow.
- ArchUnit rules are simpler: enforce domain model purity, not full hexagonal layering.
- Less structural enforcement means developers must exercise judgment on where to draw feature boundaries — code review is the primary check.
- If a use-case genuinely needs multiple inbound adapters (REST + Pub/Sub), an inbound port interface can be introduced for that specific case — it is an opt-in tool, not a blanket requirement.
