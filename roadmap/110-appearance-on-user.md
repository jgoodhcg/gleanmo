---
title: "Appearance Saved on the User"
status: draft
description: "Store Spacedash appearance (mode, palette, frame) on the user record so it follows the account, with an optional per-device override"
created: 2026-11-22
updated: 2026-11-22
tags: [ui, settings, spacedash]
priority: low
---

# Appearance Saved on the User

## Intent

Appearance (mode, palette, custom hex, frame) currently lives only in the
browser's `localStorage` (`sd-theme`, `sd-palette`, `sd-frame`,
`sd-custom-hex`, `sd-custom-vars`). That was a deliberate first-pass shortcut
(system.md Decisions, 2026-11-21: "no data model change in the first pass; a
phone and desktop can differ"). It has costs that grow with use:

- Every new browser, device, or cleared site data starts at Classic/auto.
- On iOS, the installed PWA and Safari have **separate storage**, so setting
  the palette in one does not carry to the other.
- Safari can evict script-written storage for sites not visited for a
  while (ITP), which silently resets appearance.

Saving it on the user makes appearance follow the account.

## Specification

- Add optional appearance fields to the user schema (or user settings,
  wherever `resolve-user-settings` reads from): theme `[:enum :auto :light
  :dark]`, palette `[:enum :classic :ice :rose :custom]`, custom hex
  `:string`, frame `[:enum :segmented :solid]`.
- Render `data-theme`, `data-palette`, `data-frame` and custom vars on
  `<html>` server-side from the user record, replacing the localStorage boot
  script in `ui.clj` for signed-in pages. This also removes the pre-paint
  script's flash risk.
- The Appearance controls write to the user (a plain form post, 303 back, per
  AGENTS.md), and the section header stops saying "saved on this device".
- Signed-out pages keep localStorage or just use defaults.

## Validation

- [ ] Unit test: user settings round-trip appearance; absent fields mean defaults
- [ ] E2E: set Ice palette and dark mode, open a fresh browser context, see them applied
- [ ] `just e2e-shot-series` before and after

## Scope

- No new palettes or layout options.
- No migration: absent fields fall back to today's defaults.

## Context

- `src/tech/jgood/gleanmo/ui.clj` `appearance-init-js` (boot script)
- `resources/public/js/main.js` "Spacedash appearance" block (controls)
- `src/tech/jgood/gleanmo/app/user.clj` Appearance section
- `.interface-design/system.md` Theming and Decisions (needs a new Decisions row)

## Open Questions (draft only)

- Keep a per-device override (e.g. a "this device only" toggle, stored in
  localStorage and winning over the user value), or is one appearance per
  account enough? Per-device was the original reason for localStorage.
- Should the custom palette store only the hex and derive the variables
  server-side (one source of the formula), rather than storing derived vars?
