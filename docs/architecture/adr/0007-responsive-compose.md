# ADR-0007 — Responsive Compose over absolute Figma coordinates

**Status:** Accepted
**Date:** 2026-11-25 (retrospective), recorded 2026-12-02
**Owner:** Repository owner

## Context

Early screens used absolute 390×844 Figma coordinates (`FBox`/`FText`). They broke at
other sizes, 200% font scale, dark mode and RTL. The design references are useful for
direction, not as a layout engine.

## Options

1. Keep absolute coordinates — pixel-perfect on one device, broken elsewhere.
2. Responsive Compose with constraints/weights/lazy lists and tokens — adaptive.
3. WebView/HTML UI — inconsistent platform behaviour, worse accessibility.

## Decision

Use responsive Compose with the design tokens, `heightIn`/wrap-content text,
width-capped content (≤720dp), lazy lists and theme-aware colours. Screenshots are
evidence; rendered behaviour at 100%/200%, light/dark is the contract.

## Consequences

- Layout works on phone/tablet/foldable and at large text.
- Design fidelity is approximate where the reference used absolute coordinates.
- Shared components must not reintroduce fixed text heights.
- Visual regression still needs device/screenshot review.

## Verification

`NovaNavigationUiTest`, `NovaDesignSystemTest`, `NovaReduceMotionTest`; 200% device
screenshots in `docs/screenshots/`; P2 accessibility spec.
