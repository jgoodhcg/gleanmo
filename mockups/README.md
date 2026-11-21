# Mockups

Standalone HTML design explorations. They are not part of the app.
The Dockerfile copies only `src`, `dev`, `resources` and `deps.edn`, and Tailwind scans only `src` and `resources/public/js`.

## Layout

```text
mockups/<yyyy-mm>-<topic>/<agent>/mockup-<agent>-<nn>-<slug>.html
```

- Use one directory per exploration.
- Use one subdirectory per agent, so each agent's work commits and attributes separately.
- Keep filenames when you move pages. Pages link to their siblings by name.
- Open pages directly in a browser. Some pages load ECharts and Google Fonts from a CDN.
- All mock data is fictional.

## Explorations

- `2026-09-motivating-dashboards` — dashboards for pace, streaks, milestones and creative work.
  - Claude v1: `claude/mockup-claude-00-index.html`
  - Claude v2: `claude/mockup-claude-v2-00-index.html`
  - Codex: `codex/mockup-codex-00-index.html`
  - Combined goals dashboard: `codex/mockup-codex-08-goals-dashboard.html`
    - Data proposal: `codex/goals-08-data-contract.md`
    - Browser checks: `codex/goals-08-validation.md`
  - Crit sheet: `claude/mockup-claude-crit-sheet.html` — every visualization from all four rounds, grouped by idea, each with a plate ID (A1, B3…) for comments. Screenshots in `claude/review-shots/`.
- `2026-10-goal-card` — selected-goal card redesign, mobile-first: today's amount up front, the gap to even pace, nearer thresholds (roadmap 090, 2026-10-05 notes).
  - Claude Code: `claude-code/mockup-claude-code-00-index.html`
- `2026-11-essential-redesign` — three style directions for the app-wide restyle (roadmap 087 phase 1): Ledger, Margin, Onebit.
  - Claude Code: `claude-code/mockup-claude-code-00-index.html` — self-contained, no CDNs.
  - Round two (Margin v2, Onebit v2 with color, LCARS-style; timers, workout, goals): `claude-code/mockup-claude-code-10-index.html`
  - Round three (Spacedash console theme at three levels: Ensign, Commander, Admiral; home, today, list, form, chart): `claude-code/mockup-claude-code-20-index.html`
  - Round four (Spacedash with an icon set, line and solid, at all three levels, plus Lieutenant: Ensign under a bold top-and-left frame, with color blocks only on actionable elements): `claude-code/mockup-claude-code-30-index.html`
  - **Chosen: Spacedash v1 (Lieutenant)** — `claude-code/mockup-claude-code-34-spacedash-lieutenant.html`; decision in `.decisions/ui-style-direction.json`.
  - Font candidates for v1 (seven OFL condensed faces, embedded): `claude-code/mockup-claude-code-35-spacedash-fonts.html`
- `2026-11-plan-design` — plan entity and day-planning view (roadmap 108): day timeline with planned and recorded lanes and compressed sleep (chosen), plan-on-Today list (shelved), manual add form.
  - Claude Code: `claude-code/mockup-claude-code-00-index.html`
