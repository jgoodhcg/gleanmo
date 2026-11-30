---
title: "Spacedash Accessible Coloring"
status: draft
description: "Add colorblind-safe palette preset(s), optional high-contrast / OS contrast support, and WCAG contrast verification to Spacedash v1"
created: 2026-11-30
updated: 2026-11-30
tags: [ui, accessibility, spacedash]
priority: medium
---

# Spacedash Accessible Coloring

## Intent

Spacedash v1 already routes nearly every color in the app — v1 components,
redirected legacy Tailwind classes, Choices.js, and ECharts — through a small
set of semantic CSS custom properties (`--sd-a1`..`--sd-a4`, `--sd-warn`,
`--sd-hl`, `--sd-on`, and ground tokens `--sd-bg`, `--sd-ink`, `--sd-sub`,
`--sd-row`). That makes accessibility coloring cheap to support across the
entire app without per-screen overrides.

Today, however, Spacedash has no palette designed specifically for color vision
deficiency (protanopia, deuteranopia, tritanopia), no high-contrast mode or
`prefers-contrast: more` / `forced-colors: active` handling, and no automated
WCAG contrast check across its presets and custom hex generator.

## Specification

Three incremental tiers, which can be shipped together or in order:

1. **Colorblind-safe palette preset(s)**
   - Add a high-distinction, CVD-safe palette preset (e.g., Okabe-Ito / Tol
     inspired: distinct blue, orange, sky, reddish-purple, vermilion hues that
     remain separable under protanopia, deuteranopia, and tritanopia) as a
     `:root[data-palette="..."]` block in `resources/tailwind.css`.
   - Expose the preset in the Appearance palette bar in
     `src/tech/jgood/gleanmo/app/user.clj`.
   - Document the token values and rationale in `.interface-design/system.md`
     and its Decisions table.

2. **High-contrast mode (`data-contrast` + `prefers-contrast: more`)**
   - Support an explicit contrast preference (`auto` / `standard` / `high`) via
     `data-contrast` on `<html>`, defaulting to `prefers-contrast: more` when
     set to `auto`.
   - In high contrast: increase ground separation (stronger `--sd-bg`,
     `--sd-ink`, `--sd-sub`, and `--sd-row`), deepen light-mode `--sd-a1t`..
     `--sd-warnt` mixes to meet WCAG AAA (or strict AA) on `--sd-bg`, and
     strengthen `--sd-tint` / `--sd-track`.
   - Wire `data-contrast` into `appearance-init-js` (`ui.clj`), the Appearance
     controller (`main.js`), the PWA `theme-color` meta update, and the ECharts
     `sdColor` cache key (`main.js`).
   - Add a `@media (forced-colors: active)` fallback so borders, input caps,
     and focus rings stay visible when the OS strips background fills.

3. **Baseline contrast audit & custom hex safety**
   - Audit Classic, Ice, Rose, and any new preset in both light and dark modes
     against WCAG 2.1 AA (4.5:1 normal text, 3:1 large text / UI components)
     for `--sd-on` on accent fills, `--sd-a*t` on `--sd-bg`, and `--sd-sub` on
     `--sd-bg`.
   - Evaluate migrating `customVars()` in `main.js` from fixed-lightness HSL to
     OKLCH (or luminance-clamped colors) so user-picked custom hex palettes keep
     consistent perceptual contrast across hues.
   - Audit the few remaining non-token color maps (`event-colors` in
     `overview.clj`; physical hold/tape colors in `boulder.clj`, which should
     rely on text labels rather than palette remapping).

## Validation

- [ ] Contrast check passes for every preset (light and dark, normal and high
      contrast) for `--sd-ink`, `--sd-sub`, `--sd-a1t`..`--sd-warnt` on
      `--sd-bg`, and `--sd-on` on `--sd-a1`..`--sd-a4` / `--sd-warn`
- [ ] CVD simulation check (protanopia, deuteranopia, tritanopia) confirms
      accent roles (`a1` primary, `a3` interactive/selected, `warn` running /
      destructive) remain distinguishable in the colorblind-safe preset
- [ ] E2E check: Appearance controls persist and apply the new preset /
      contrast setting across reload, and ECharts picks up the updated tokens
- [ ] `just validate` and `just e2e-shot-series` before and after UI changes

## Scope

- Token-level coloring and contrast rules only; no new layout variants or
  per-screen exceptions (Spacedash rule 3).
- Non-color accessibility (keyboard navigation, tab order, ARIA landmarks)
  stays in `roadmap/060-keyboard-navigation.md`.
- Persisting appearance preferences on the user record stays in
  `roadmap/110-appearance-on-user.md` (if 110 lands first or alongside, add the
  new palette/contrast values to the user schema enum there).
- Physical climbing hold/tape colors in `boulder.clj` represent real-world
  colors and should not be palette-remapped.

## Context

- `.interface-design/system.md` — Spacedash v1 tokens, Theming, and Decisions
- `resources/tailwind.css` — `:root[data-palette=...]` tokens (lines 57–116),
  and three controls that currently hardcode `#000` inside `background-image`
  instead of `var(--sd-on)`:
  - `select:not([multiple])` chevron SVG (line 537)
  - `input[type="checkbox"]:checked` checkmark SVG (line 603)
  - `input[type="radio"]:checked` radial gradient (line 633)
  (Fine as long as filled accents keep `--sd-on: #000`; convert to
  `mask-image` / `var(--sd-on)` if any high-contrast preset needs dark fills
  with `#fff` text.)
- `resources/tailwind.config.js` — legacy color aliases to `--sd-*`
- `src/tech/jgood/gleanmo/ui.clj` — `appearance-init-js` pre-paint script and
  hardcoded `#f7f4ee` / `#141413` `theme-color` meta tags
- `src/tech/jgood/gleanmo/app/user.clj` — `appearance-settings` button bars
- `resources/public/js/main.js` — `sdColor` cache key (currently `data-theme`
  and `data-palette` only), `customVars()` HSL formula, and Appearance storage
- `src/tech/jgood/gleanmo/app/overview.clj` — hardcoded `event-colors` map
- `roadmap/110-appearance-on-user.md` — related user-persisted appearance draft

## Open Questions (draft only)

- Which scope do we want first: just a colorblind-safe palette preset, a
  separate High Contrast toggle (orthogonal to palette), or both?
- Should high contrast keep `--sd-on: #000` on bright fills (matching Spacedash
  v1 and avoiding the 3 SVG/gradient tweaks), or allow darker fills with white
  text?
- Should `prefers-contrast: more` automatically activate high contrast when the
  user has not explicitly chosen otherwise?
- For custom hex palettes, is OKLCH derivation worth adopting now, or should
  we keep the existing HSL formula until custom palettes get a dedicated pass?
- What should the colorblind-safe preset be named in the Appearance UI (e.g.,
  "Accessible", "Colorblind", "High Contrast", or a descriptive name alongside
  Classic / Ice / Rose)?
