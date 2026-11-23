---
title: "Spacedash screen iterations"
status: active
description: "Every screen in priority order: the Spacedash v1 first pass (shared layer applied, no hierarchy changes) and the user's in-depth re-evaluation of each screen afterwards"
created: 2026-11-21
updated: 2026-11-22
tags: [ui, ux, design, redesign, spacedash]
priority: medium
---

# Spacedash screen iterations

## Intent

Spacedash v1 (`.interface-design/system.md`) is applied in two passes.
This unit is the ordered worklist for both, so the user's in-depth pass can
start at the top and walk down.

- **First pass (agent):** move the screen onto the shared layer (frame, tokens,
  pills, button bars, input caps, Choices.js restyle, running indicator) and fix
  what breaks. No changes to what a screen shows or its hierarchy. Ideas go in
  the notes column instead.
- **In-depth pass (user):** the per-screen essential-information iteration from
  roadmap 087 phase 2: job, primary question, ranking, removal, rearrangement,
  phone and desktop review.

Parent: [087-essential-information-redesign.md](./087-essential-information-redesign.md).
Full route audit: [screen-inventory.md](./screen-inventory.md).

## Specification

### Ledger (priority order)

Order is by usage: 087's page order plus known habits (timers with a location
on every log, daily Today use, live workout and bouldering sessions). The user
confirms or reorders it; replace the estimate with request counts if they
become available.

First-pass states: **pending**, **done**, **blocked** (with a note).
In-depth states: **pending**, **briefed**, **iterating**, **reviewed**, **retired**.

| # | Screen | Route | First pass | In-depth | Notes for the in-depth pass |
|---|---|---|---|---|---|
| 1 | Home and activity timeline | `/app`, `/app/timeline` | done | iterating | 2026-11-22: Home is now shortcuts (running now, the five most-used logs, pinned goals, less-used logs, pages), ordered by 90-day entry counts. The timeline moved to `/app/timeline` and took the Log tab's place in the nav. The timeline uses two-line entries, accent icons, and the secondary accent for dates and times. The frame clock shows the date on phone. |
| 2 | Today | `/app/task/today` | done | iterating | Progress and task rows use spacing in place of card outlines. |
| 3 | Timers workspace | `/app/timers` | done | iterating | The location pin is in the input cap. Start and recent-log rows have no card backgrounds. |
| 4 | Generic CRUD form (new and edit, log entities first) | `/app/crud/form/<entity>/…` | done | pending | New mood logs use the rendered valence default for change tracking. Field icons remain an in-depth detail. |
| 5 | Logging hub | `/app/log` | retired | — | 2026-11-22: redirects to Home, which carries the same shortcuts. |
| 6 | Workout workspace | `/app/exercise/session` | done | pending | The workout browser test covers running and stopped sets and summary editing. |
| 7 | Bouldering workspace | `/app/boulder/session` | done | pending | Covered by the after-series capture. |
| 8 | Generic CRUD list (list, table, cards) | `/app/crud/<entity>` | done | pending | Covered by the after-series capture. |
| 9 | Goals dashboard | `/app/goals` | done | iterating | The list uses right-aligned pin buttons, wrapping details, and full-width progress on narrow screens. Spacing separates rows. |
| 10 | Goal detail | `/app/goal/:id` | done | pending | Covered by the after-series capture. |
| 11 | Focus | `/app/task/focus` | done | pending | Covered by the after-series capture. |
| 12 | Workout summary | `/app/exercise/session/:id/summary` | done | pending | Summary uses shared KPI typography, section headers and action pills. |
| 13 | Bouldering summary and problems | `/app/boulder/session/:id/summary`, `/app/boulder/problems` | done | pending | Summary uses shared KPIs and action pills. Wall filters expose their selected state. |
| 14 | Generic heatmap | `/app/viz/<entity>` | done | pending | Heatmap cards use palette tokens and fit the available desktop width. The fragment cache version changed. |
| 15 | Meditation, habit, BM statistics; medication history | `/app/stats/…` | done | pending | Statistics use shared form controls. BM chart marks and CRUD tags use restrained accents. |
| 16 | Year calendar and event form | `/app/calendar/…` | done | pending | Calendar uses the shared frame and an outlined event marker. Day buttons open the add-event form. The year grid remains desktop-only. |
| 17 | Activity logs, entities, stats dashboards | `/app/dashboards/…` | done | pending | Dashboard links use shared cards with accent icons and visible keyboard focus. |
| 18 | New and edit goal | `/app/goals/new`, `/app/goal/:id/edit` | done | pending | Measurement and time zone use searchable selects. The progress field uses its visible default for change tracking. |
| 19 | Entity timer pages | `/app/timer/<entity>` | done | pending | Shares the timer cards with row 3 |
| 20 | User settings | `/app/my-user`, `/app/users/:id/edit` | done | pending | Appearance (mode, palette, frame) added, stored per device |
| 21 | Sign in, sign up, link sent, verification | `/signin` … | done | pending | Authentication routes use the public frame, shared input caps and action pills. |
| 22 | Public home and about | `/`, `/about/` | done | pending | Landing and About use the public frame. |
| 23 | Monitoring and database browser | `/app/monitoring/…`, `/app/db` | done | pending | Monitoring and database browser use shared headings and controls. Privileged views need a super-user visual check. |
| 24 | API tokens and Cronometer import | `/app/api-tokens`, `/app/cronometer` | done | pending | Revoke and Disconnect use destructive pills. The token reveal controls wrap on narrow screens. |

### Every screen, grouped under its ledger row

The in-depth pass reviews each of these explicitly; a shared fix on the
generic row does not count as review of an entity-specific screen.

1. **Home:** `/app` (timeline, running-now strip, pinned goals, quick actions).
2. **Today:** `/app/task/today` (quick add, completed and unfinished, defer and snooze).
3. **Timers:** `/app/timers` (idle, running, multiple, location, relocate, recent logs).
4. **CRUD forms**, new and edit, in this order: habit-log, project-log,
   medication-log, bm-log, symptom-log, mood-log, meditation-log, reading-log,
   calendar-event, task, exercise-set, exercise-line, exercise-session,
   boulder-problem, boulder-attempt, boulder-session, habit, project,
   medication, meditation, location, book, book-source, exercise,
   symptom-episode, goal, cruddy. Inline relation creation
   (`/app/crud/inline/<entity>/new`) is reviewed with its parent form.
5. **Logging hub:** `/app/log`.
6. **Workout:** `/app/exercise/session` (idle, running, ended, sets, line add and edit).
7. **Bouldering:** `/app/boulder/session` (idle, running, ended, attempts, problem picker).
8. **CRUD lists** (list, table and card modes), same entity order as row 4.
9. **Goals dashboard:** `/app/goals`.
10. **Goal detail:** `/app/goal/:id` (ruler, history, preferences).
11. **Focus:** `/app/task/focus` (alias `/app/task`), filters.
12. **Workout summary:** `/app/exercise/session/:id/summary`.
13. **Bouldering:** `/app/boulder/session/:id/summary`, `/app/boulder/problems`.
14. **Heatmaps** `/app/viz/<entity>`: habit-log, project-log, medication-log,
    reading-log, meditation-log, mood-log, symptom-log, bm-log,
    exercise-session, boulder-session.
15. **Statistics:** `/app/stats/habit-patterns`, `/app/stats/meditation`,
    `/app/stats/bm`, `/app/stats/medication-history`.
16. **Calendar:** `/app/calendar/year`, `/app/calendar/event-form`.
17. **Dashboards:** `/app/dashboards/activity-logs`, `/app/dashboards/entities`,
    `/app/dashboards/stats`.
18. **Goal editor:** `/app/goals/new`, `/app/goal/:id/edit`.
19. **Entity timers:** `/app/timer/project-log`, `/app/timer/meditation-log`,
    `/app/timer/reading-log`.
20. **User:** `/app/my-user`, `/app/users/:id`, `/app/users/:id/edit`.
21. **Auth:** `/signin`, `/signup`, `/link-sent`, `/verify-link`, `/verify-code`.
22. **Public:** `/`, `/about/`.
23. **Admin:** `/app/monitoring/performance`, `/app/monitoring/db`, `/app/db`, `/app/db/:type`.
24. **Integrations:** `/app/api-tokens`, `/app/cronometer`.

Shared surfaces (navigation shell, list controls, form controls, charts,
global feedback) are reviewed inside their parent screens; see the
"Shared and embedded surfaces" table in `screen-inventory.md`.
The mobile navigation opens the shared menu on its own page at `/app/more`.

## Validation

- [x] Every ledger row has a first-pass state of done or blocked
- [x] Series capture before the shared layer lands and after the first pass
- [x] `just e2e-test-all` passes after the first pass; before/after pairs recorded
- [ ] Every ledger row reaches **reviewed** or **retired** in the in-depth column

On 2026-11-21, the baseline and first-pass series each captured 70 frames.
All 26 browser suites passed, and 114 named before/after screenshots paired.
The Ice palette persisted from Settings to the goal editor on a light phone
viewport and a dark desktop viewport.
The privileged monitoring and database views still need a browser check with
a local super-user fixture.

## Scope

- First pass: no feature, data model, or hierarchy changes.
- In-depth pass: hierarchy and content changes are in scope; a missing
  capability gets its own work unit (087 scope).

## Context

- Design system: `.interface-design/system.md`; decision: `.decisions/ui-style-direction.json`.
- Reference mockup: `mockups/2026-11-essential-redesign/claude-code/mockup-claude-code-34-spacedash-lieutenant.html`.
- Screenshot manifest for series ticks: `e2e/scripts/manifest.ts`.
