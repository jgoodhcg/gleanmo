---
title: "Spacedash screen iterations"
status: active
description: "Every screen in priority order: the Spacedash v1 first pass (shared layer applied, no hierarchy changes) and the user's in-depth re-evaluation of each screen afterwards"
created: 2026-11-21
updated: 2026-11-21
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
| 1 | Home and activity timeline | `/app` | done | pending | Event colours are still user hex values; type icons are sub-grey, not per-type accents |
| 2 | Today | `/app/task/today` | done | pending |  |
| 3 | Timers workspace | `/app/timers` | done | pending | Running state not checked visually (series account has none) |
| 4 | Generic CRUD form (new and edit, log entities first) | `/app/crud/form/<entity>/…` | done | pending | Pre-existing: new mood-log shows valence "changed" on load; no field icons in input caps yet |
| 5 | Logging hub | `/app/log` | done | pending |  |
| 6 | Workout workspace | `/app/exercise/session` | done | pending | Not checked visually; e2e not rerun |
| 7 | Bouldering workspace | `/app/boulder/session` | done | pending | Not checked visually; e2e not rerun |
| 8 | Generic CRUD list (list, table, cards) | `/app/crud/<entity>` | done | pending | Not checked visually |
| 9 | Goals dashboard | `/app/goals` | done | pending | Goal chart hex colours resolved by the main.js chart theming; not checked visually |
| 10 | Goal detail | `/app/goal/:id` | done | pending | Same as 9 |
| 11 | Focus | `/app/task/focus` | done | pending | Not checked visually |
| 12 | Workout summary | `/app/exercise/session/:id/summary` | pending | pending | Shared layer only (tokens, frame, pills, inputs); no per-screen pass yet |
| 13 | Bouldering summary and problems | `/app/boulder/session/:id/summary`, `/app/boulder/problems` | pending | pending | Shared layer only (tokens, frame, pills, inputs); no per-screen pass yet |
| 14 | Generic heatmap | `/app/viz/<entity>` | pending | pending | Shared layer only (tokens, frame, pills, inputs); no per-screen pass yet |
| 15 | Meditation, habit, BM statistics; medication history | `/app/stats/…` | pending | pending | Shared layer only (tokens, frame, pills, inputs); no per-screen pass yet |
| 16 | Year calendar and event form | `/app/calendar/…` | pending | pending | Shared layer only (tokens, frame, pills, inputs); no per-screen pass yet |
| 17 | Activity logs, entities, stats dashboards | `/app/dashboards/…` | pending | pending | Shared layer only (tokens, frame, pills, inputs); no per-screen pass yet |
| 18 | New and edit goal | `/app/goals/new`, `/app/goal/:id/edit` | pending | pending | Shared layer only (tokens, frame, pills, inputs); no per-screen pass yet |
| 19 | Entity timer pages | `/app/timer/<entity>` | done | pending | Shares the timer cards with row 3 |
| 20 | User settings | `/app/my-user`, `/app/users/:id/edit` | done | pending | Appearance (mode, palette, frame) added, stored per device |
| 21 | Sign in, sign up, link sent, verification | `/signin` … | pending | pending | Shared layer only (tokens, frame, pills, inputs); no per-screen pass yet |
| 22 | Public home and about | `/`, `/about/` | pending | pending | Shared layer only (tokens, frame, pills, inputs); no per-screen pass yet |
| 23 | Monitoring and database browser | `/app/monitoring/…`, `/app/db` | pending | pending | Shared layer only (tokens, frame, pills, inputs); no per-screen pass yet |
| 24 | API tokens and Cronometer import | `/app/api-tokens`, `/app/cronometer` | pending | pending | Shared layer only (tokens, frame, pills, inputs); no per-screen pass yet |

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

## Validation

- [ ] Every ledger row has a first-pass state of done or blocked
- [ ] Series capture before the shared layer lands and after the first pass
- [ ] `just e2e-test-all` passes after the first pass; before/after pairs recorded
- [ ] Every ledger row reaches **reviewed** or **retired** in the in-depth column

## Scope

- First pass: no feature, data model, or hierarchy changes.
- In-depth pass: hierarchy and content changes are in scope; a missing
  capability gets its own work unit (087 scope).

## Context

- Design system: `.interface-design/system.md`; decision: `.decisions/ui-style-direction.json`.
- Reference mockup: `mockups/2026-11-essential-redesign/claude-code/mockup-claude-code-34-spacedash-lieutenant.html`.
- Screenshot manifest for series ticks: `e2e/scripts/manifest.ts`.
