# ADR-0001 — Single-module modular monolith

**Status:** Accepted
**Date:** 2026-11-19 (retrospective), recorded 2026-12-02
**Owner:** Repository owner

## Context

NOVA has presentation, domain, engine and platform concerns. A multi-module Gradle
split (`:core`, `:feature:*`, `:engine`) would add build ceremony before there is a
measured need. The codebase is maintained by one developer with AI assistance.

## Options

1. Multi-module from day one — strong boundaries, slower builds/refactors.
2. Single `:app` with feature packages — fast iteration, boundaries by convention.
3. One flat package — no boundaries.

## Decision

Use a single `:app` module with `core/*`, `engine/*`, `feature/*` packages and
explicit dependency direction. Split modules only when build time, ownership or
reuse justifies it.

## Consequences

- Fast builds and simple Hilt/Room setup.
- Boundaries are enforced by review and tests, not the compiler.
- Future extraction is possible because packages mirror modules.
- Risk: package drift; mitigated by architecture review and import rules in review.

## Verification

`ARCHITECTURE.md` layer table; code review; no circular feature-to-engine writes.
