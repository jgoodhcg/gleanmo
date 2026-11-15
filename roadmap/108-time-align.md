---
title: "Time Align Daily Loop"
status: draft
description: "Daily planning, tracking, and variance review through read-time comparison of plan items against activity logs"
created: 2026-11-15
updated: 2026-11-15
tags: [planning, timers, analytics, ux, new-entity]
priority: medium
---

# Time Align Daily Loop

## Intent

Connect daily planning, time tracking, and reflection through one loop: `plan -> act -> record -> compare -> adjust`.
Earlier Time Align prototypes collapsed day comparison into a single daily score.
One blended score hides why a plan diverged and rewards leaving days unplanned.
This design replaces that score with separate read-time diagnostics that map directly to future plan adjustments.

## Specification

### Schema (`plan-item`)

Store only intentions and optional variance tags in `src/tech/jgood/gleanmo/schema/plan_schema.clj`.
Compute all overlaps, shortfalls, shifts, and historical series at read time from source logs, matching `goal` (`src/tech/jgood/gleanmo/schema/goal_schema.clj:5-7`).

```clojure
(def plan-item
  [:map {:closed true}
   [:xt/id :plan-item/id]
   [::sm/type [:enum :plan-item]]
   [::sm/created-at :instant]
   [::sm/deleted-at {:optional true} :instant]
   [:user/id :user/id]
   [:plan-item/day :local-date]
   [:plan-item/time-zone :string]
   [:plan-item/label {:optional true} :string]

   ;; Target reuses goals/registry vocabulary so existing timers match automatically
   [:plan-item/source [:enum :project-log :reading-log :meditation-log
                       :exercise-session :boulder-session
                       :habit-log :medication-log :other]]
   [:plan-item/project-id    {:optional true} :project/id]
   [:plan-item/book-id       {:optional true} :book/id]
   [:plan-item/meditation-id {:optional true} :meditation/id]
   [:plan-item/habit-id      {:optional true} :habit/id]
   [:plan-item/medication-id {:optional true} :medication/id]
   [:plan-item/task-id       {:optional true} :task/id]

   ;; Mode A: Anchored window (interval block, or arrival window for point logs)
   [:plan-item/beginning {:optional true} :instant]
   [:plan-item/end       {:optional true} :instant]

   ;; Mode B: Flexible daily budget (interval sources only, no clock window)
   [:plan-item/budget      {:optional true} :positive-int]
   [:plan-item/budget-unit {:optional true} [:enum :minutes]]

   ;; Optional end-of-day tag on the primary cause of variance
   [:plan-item/variance-cause {:optional true}
    [:enum :scope :interruption :wrong-slot :low-energy :reprioritized :forgot-timer]]
   [:plan-item/notes {:optional true} :string]])
```

### Temporal and Write-Time Rules

Enforce cross-field rules in `src/tech/jgood/gleanmo/schema/rules.clj`:

- Omit `:plan-item/timestamp`; represent point-event timing with `[beginning, end)` or `day` alone.
- Require `beginning` and `end` together with `beginning < end`.
- Require `budget` and `budget-unit` together.
- Require interval sources to carry either `[beginning, end)` or `budget`, never both.
- Reject `budget` on point sources (`:habit-log`, `:medication-log`); accept `[beginning, end)` as an arrival window or `day` alone for anytime completion.
- Keep `:day` on `plan-item` only, and do not add `:day` to existing log entities.
- Day reads on source logs reuse `range-scan` and `overlap-scan` (`src/tech/jgood/gleanmo/db/queries.clj:1504-1580`) and split intervals at DST-aware local midnight (`src/tech/jgood/gleanmo/goals/calc.clj:141-160`).

### Read-Time Comparison (`align/calc.clj`)

Merge intervals within each activity first via `goals/calc/merge-intervals`.
Compute window intersections via a sweep-line `intersect-intervals` helper.

Report four unblended dimensions over waking hours $W$:

1. **Confidence:** Tracked share $U(R) / W$, used as a data-quality gate rather than a performance grade.
2. **Volume:** Signed shortfall $\max(0, d_P(a) - d_R(a))$ and overrun $\max(0, d_R(a) - d_P(a))$ per activity, budget recall, and unplanned duration.
3. **Timing:** Window overlap $U(P_a \cap R_a)$, displaced volume $\min(d_P(a), d_R(a)) - o(a)$, and start slip $\Delta t$ on `[beginning, end)` items only.
4. **Slack:** Planned share $U(P) / W$, counting `(end - beginning)` plus `budget` on interval sources while giving point-source arrival windows `0` duration load.

For point sources, a matching log on `day` satisfies completion, and `beginning <= timestamp < end` satisfies the window.
Point-source $\Delta t$ is `0` inside `[beginning, end)` and equals the signed distance to the nearest bound outside it.

### UI (`/app/align`) and Adjustment Loop

Explore the layout in mobile-first mockups before building, following `roadmap/087-essential-information-redesign.md`.

```text
┌───────────────────────────────────────────────────────────┐
│  ◀  Sat, Nov 14  ▶       Planned: 5.5h / 16h (34% slack)  │
│                          Tracked: 6.2h  |  Unplanned: 1.4h│
├───────────────────────────────────────────────────────────┤
│  FLEXIBLE BUDGETS                                         │
│  📖 Reading          45m / 45m  ████████████  [▶ Start]   │
│  📋 Gleanmo          1.2h / 2h  ███████░░░░░  [▶ Start]   │
├───────────────────────────────────────────────────────────┤
│  ANCHORED TIMELINE        PLANNED          RECORDED       │
│  08:00                    [🏋️ Exercise ]                  │
│  09:00                    [📋 Work     ]   [📋 Work     ] │
│  10:00                    [📋 Work     ]   [📋 Work     ] │
│  ...                                                      │
│  17:00                                     [🏋️ Exercise ] │
├───────────────────────────────────────────────────────────┤
│  BIGGEST DELTA                                            │
│  🏋️ Exercise: 60m/60m volume, +9h shift (0% window hit)   │
│  Why? [wrong-slot] [interruption] [low-energy] [reprior.] │
└───────────────────────────────────────────────────────────┘
```

- **Morning:** Quick-add uses Choices.js (`data-enhance "choices"`) for targets plus `minutes` or `start-end`. Warn when slack drops below `25%` or exceeds trailing 14-day p75 tracked time.
- **During day:** `[Start]` posts directly to `/app/timers/start/<entity>` (`roadmap/066-unified-timer-page.md`).
- **Evening:** Clicking a log or gap opens time edits, and one tap records `variance-cause` on the day's largest delta.
- **Adjust (7–14 day patterns):** High recall with consistent $+\Delta t$ points to shifting the window or switching to a budget. Repeated overruns point to p75 sizing or transition buffers, and afternoon collapse under low slack points to capping planned hours.

## Validation

- [ ] Mobile and desktop mockups reviewed and decisions recorded in this unit.
- [ ] `plan-item` follows the `AGENTS.md` new-entity checklist and `schema/rules.clj` write-time validation.
- [ ] Unit tests cover `intersect-intervals`, DST midnight splits, self-overlap merging, displaced volume, and point-source arrival windows.
- [ ] E2E covers adding anchored and flexible items, starting a timer from `/app/align`, viewing alignment, and tagging variance; `test-smoke.ts` and `manifest.ts` include `/app/align`.

## Scope

Not included:

- A single composite daily alignment score.
- Adding `:day` to existing log schemas.
- Automatic plan mutation without user confirmation.

## Context

- Interval math and DST midnight splitting: `src/tech/jgood/gleanmo/goals/calc.clj:28-31,129-160`.
- Shared target registry: `src/tech/jgood/gleanmo/goals/registry.clj:12-31`.
- Read-time calculation pattern: `src/tech/jgood/gleanmo/schema/goal_schema.clj:5-7`.
- Index-seeking day and overlap queries: `src/tech/jgood/gleanmo/db/queries.clj:1504-1580,1617`.
- Write-time cross-field rules: `src/tech/jgood/gleanmo/schema/rules.clj`.
- Related units: [094-today-plan.md](./094-today-plan.md), [066-unified-timer-page.md](./066-unified-timer-page.md), [036-timer-overlap-metrics.md](./036-timer-overlap-metrics.md), [032-task-activity-logs.md](./032-task-activity-logs.md), [010-calendar.md](./010-calendar.md), and [104-recorded-time-zone.md](./104-recorded-time-zone.md).

## Open Questions (draft only)

- Relationship to [094-today-plan.md](./094-today-plan.md): keep `/app/align` separate from Today, or combine `day-item` and `plan-item` into one daily plan surface?
- External calendar commitments ([010-calendar.md](./010-calendar.md)): import them as anchored `plan-item` rows, or overlay `calendar-event` records directly at read time?
- How do non-timer commitments (such as meetings or errands under `:other`) enter recorded actuals without manual timer runs?
- Waking horizon $W$: configure fixed daily wake/sleep bounds on user settings, or derive bounds from sleep/biometric records ([056-cronometer-integration.md](./056-cronometer-integration.md)) when present?
- Mid-day replanning: edit `plan-item` rows in place, or retain a morning baseline snapshot to separate external schedule disruption from execution drift?

## Notes
