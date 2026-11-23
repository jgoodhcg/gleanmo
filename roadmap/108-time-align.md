---
title: "Time Align Daily Loop"
status: ready
description: "Daily planning on /app/plan: plan-item records (anchored windows, flexible budgets, or 'sometime today') compared at read time against activity logs on a sleep-compressed timeline"
created: 2026-11-15
updated: 2026-11-22
tags: [planning, timers, analytics, ux, new-entity, api]
priority: high
---

# Time Align Daily Loop

## Intent

Connect daily planning, time tracking, and reflection through one loop: `plan -> act -> record -> compare -> adjust`.
Earlier Time Align prototypes (`jgoodhcg/time-align`, `jgoodhcg/time-align-mobile`, 2019–2023) stored `periods` with a `:planned` boolean inside `buckets` and collapsed the comparison into one daily score.
One blended score hides why a plan diverged and rewards leaving days unplanned.
This unit keeps the planned-beside-actual picture and replaces the score with separate read-time diagnostics.

AI agents will create most plans through the existing API (`src/tech/jgood/gleanmo/api.clj`).
A manual way to create them is still required.

**Original target:** v0 in production by Sunday evening 2026-11-22; paused on that date to resume later. The user merges and pushes; agents prepare and verify.

## Decisions (2026-11-21)

Mockups: `mockups/2026-11-plan-design/claude-code/` (open `mockup-claude-code-00-index.html`).

| # | Decision | Notes |
|---|---|---|
| 1 | **Mockup A: a separate `/app/plan` day page** with a planned lane beside a recorded lane | The user: "I love A." The page is `01-day-lanes.html`. |
| 2 | Mockup B (a plan section on Today, 094) is **kept for later**, not built in v0 | The user doesn't expect to use it much yet. It can read the same data later. |
| 3 | Mockup C's manual add form (one form, three modes) is **approved as is** | The user expects feedback after real use. |
| 4 | **Every plan has a target** (`source` required) in v0 | Don't rule out untargeted plans or imported calendar events. Making `source` optional and widening the enum later are both non-breaking (see Extensibility). |
| 5 | **One target per plan; plans may overlap**, just as timers can | "I often work on two things at the same time." Accept the overlap wonkiness rather than modelling multi-target plans. |
| 6 | Plan modes: **anchored** `[beginning, end)`, **budget** (N minutes today), or **day only** (sometime today) | Matches the handoff decision. A point source with a window means "log this between these times". |
| 7 | **Waking hours are a user setting**; the timeline compresses the sleeping hours to thin bands | As in HEY Calendar's day view. |
| 8 | **Math scope:** all four 108 diagnostics, delivered in v0 as per-plan verdicts plus a day header; the evening "why" tag and 7–14 day patterns come after v0 | The user wanted the full math but hadn't seen it explained. This split is the agent's proposal and is open to change. |
| 9 | **The API needs no new endpoint**: add `:plan-item` to an `api/access.clj` permission group | `POST /api/v1/tx` creates plans and `GET /api/v1/entities/plan-item` lists them. |

## v0 Schema

### `plan-item` (`src/tech/jgood/gleanmo/schema/plan_schema.clj`)

A plan stores only its intention.
Every comparison is computed from the source logs at read time, matching `goal` (`schema/goal_schema.clj`).
It uses only `::sm/*` meta fields, never `sm/legacy-meta`.

```clojure
(def plan-item
  [:map {:closed true}
   [:xt/id :plan-item/id]
   [::sm/type [:enum :plan-item]]
   [::sm/deleted-at {:optional true} :instant]
   [::sm/created-at :instant]
   [:user/id :user/id]
   [:plan-item/label {:optional true, :crud/priority 1} :string]

   ;; Target. The vocabulary follows goals/registry; one target per plan.
   ;; An absent relation id means any log of the source ("any reading").
   [:plan-item/source {:crud/priority 2}
    [:enum :project-log :reading-log :meditation-log
     :exercise-session :boulder-session
     :habit-log :medication-log]]
   [:plan-item/project-id    {:optional true} :project/id]
   [:plan-item/book-id       {:optional true} :book/id]
   [:plan-item/meditation-id {:optional true} :meditation/id]
   [:plan-item/habit-id      {:optional true} :habit/id]
   [:plan-item/medication-id {:optional true} :medication/id]

   ;; Every plan belongs to one local day in its own time zone.
   [:plan-item/day :local-date]
   [:plan-item/time-zone :string]

   ;; Anchored mode. For a point source this is an arrival window.
   [:plan-item/beginning {:optional true} :instant]
   [:plan-item/end       {:optional true} :instant]

   ;; Budget mode: interval sources only, no clock window.
   [:plan-item/budget      {:optional true} :int]
   [:plan-item/budget-unit {:optional true} [:enum :minutes]]

   [:plan-item/notes {:optional true} :string]])
```

Why these choices:

- **`day` is stored on every plan, including anchored ones.**
  It is the intended day, which is a domain fact: an agent planning tomorrow at 23:00 still means tomorrow.
  It also makes the page read an equality scan on `user + day`.
  For anchored plans a rule ties it to the local date of `beginning`.
  `nutrition-day/day` is the precedent for a date-only record; the plan's own day is the justification here.
- **`budget` is not a duplicated duration.**
  The `AGENTS.md` rule against generic duration fields targets values derivable from interval boundaries.
  A budget has no boundaries, and the rules forbid combining it with `[beginning, end)`.
  It carries a one-member `budget-unit` enum, per the measured-value rule.
- **No `running` flag.** A plan is not a timer entity.
- **No `done` flag.** Completion is read from logs, so correcting a log corrects the plan.
- **Mid-day replanning edits plans in place.**
  XTDB keeps entity history, so a morning baseline can be recovered later through a `db/queries.clj` history query if 108's adjust loop ever needs it.
  v0 stores no snapshot.

### Write-time rules (`schema/rules.clj`, `checked-entities {:plan-item :all}`)

- `beginning` and `end` are both present or both absent, with `beginning < end`.
- `budget` and `budget-unit` are both present or both absent, with `budget > 0`.
- A plan never has both a window and a budget (v0).
- `budget` is rejected on point sources (`:habit-log`, `:medication-log`): a habit log has no duration.
- When anchored, `day` equals the local date of `beginning` in `time-zone`. A window may cross midnight; it belongs to the day it starts.
- A relation id must match its source (`project-id` only with `:project-log`, and so on). Exercise and boulder sessions take no relation in v0.
- Ownership: a relation id must name a record the user owns. Reuse the shape of `ownership-errors`.
- Overlapping plans are allowed (decision 5).

Rules run in `db/mutations.clj`, so they cover browser forms, the API, and REPL writes.
**Verify whether `POST /api/v1/tx` with `dry_run` surfaces rule errors.**
`api/resolve-op` currently runs only malli `schema-errors`.
If dry runs skip rules, add a rules check there, since agents rely on dry runs.

### Waking hours (`user` schema)

```clojure
[:user/wake-time  {:optional true} :local-time]   ; default 07:00 when absent
[:user/sleep-time {:optional true} :local-time]   ; default 23:00; earlier than wake-time means after midnight
```

This adds a `:local-time` type (`[:fn t/time?]`).
Follow the new-field-type order: schema registry → input renderer → form converter → list formatter.
If that is too much for Sunday, a settings-page-only input is acceptable.
The registry type is still required so the CRUD parser doesn't choke.
Read the setting through `resolve-user-settings`.

### Extensibility (what v0 does not box out)

All of these are additive under "add, don't rewrite":

- **Untargeted plans or calendar events (decision 4):** make `source` optional, or add `:other`.
  `label` already exists for display, and such plans render on the timeline with no recorded comparison.
  Calendar events (010) can also be overlaid at read time without becoming plans.
- **More sources:** widen the `source` enum (for example `:boulder-attempt` or `:mood-log`).
- **A window plus a budget** ("30m of reading this evening"): relax the rule. Stored data stays valid.
- **Multi-target plans:** add set-valued `plan-item/project-ids`. Not planned (decision 5).
- **Variance tagging:** add the optional `plan-item/variance-cause` enum from the earlier draft.
- **Provenance** (agent-proposed or chosen by hand): add an optional field later if it turns out to matter.

## Read-time comparison (`src/tech/jgood/gleanmo/plan/calc.clj`)

Pure functions over plans plus recorded rows; unit-test them without a database.
Reuse `goals/calc` `merge-intervals` and its DST-aware local-midnight split.
Add a sweep-line `intersect-intervals`.

**Per plan (the v0 verdict on each row and block):**

| Mode | Interval source | Point source |
|---|---|---|
| Anchored | Recorded minutes inside the window, start slip (first matching log start minus `beginning`), and recorded minutes outside the window that day | Hit when a log satisfies `beginning <= timestamp < end`; otherwise the signed distance to the nearest bound |
| Budget | Recorded minutes that day out of `budget`, giving a shortfall or overrun | (rejected by the rules) |
| Day only | Done when any matching log exists that day, plus the total minutes | Done when any matching log exists that day |

**Day header (all four diagnostics, unblended):**

1. **Confidence:** the union of all recorded intervals within waking hours, divided by the waking duration. It is a data-quality gate, not a grade.
2. **Volume:** the sum of budget plus anchored shortfalls and overruns, and **unplanned** minutes: recorded interval time whose target has no plan that day.
3. **Timing:** the share of anchored plans that hit their window, with the median start slip.
4. **Slack:** planned load divided by waking duration. Planned load is the union of anchored windows plus the sum of budgets; point windows count as 0.

**Overlap wonkiness (decision 5), accepted explicitly:**

- Each plan is compared with its own target's logs independently.
  Two overlapping plans on the same target can both claim the same log.
- Day totals use unions, so overlapping plans and overlapping timers count once.
- A log that matches several plans is not "unplanned".

## UI

### `/app/plan?day=YYYY-MM-DD` (mockup A)

- The header has previous and next day, the date, and `+ Plan`.
  The subline reads "Awake 07:00–23:00 · planned Xh of Yh · tracked Zh".
- **Anytime today:** budget plans with a progress bar and `▶ Start`, and day-only plans with `✓ Log` or `▶ Start` (done rows show `✓ HH:MM`).
- **Timeline:** sleeping hours collapse to fixed thin bands, and waking hours scale linearly.
  It has two lanes, planned (dashed outlines) and recorded (filled).
  Each lane has a narrow left rail for point items: a dashed bracket for a point plan's window, a dot for a point log.
  A dotted outline marks a recorded block with no plan, and a red "now" line appears on today.
  Overlapping blocks in a lane split the lane width, as calendar apps do.
- **Footer stats:** the day-header diagnostics above.
- Tapping a dashed block opens the plan's edit form (generic CRUD). Tapping a filled block opens that log's edit form.
- `▶ Start` posts to the existing `/app/timers/start/<entity>` (`app/timers.clj`).
  Pass the relation id where the timer form accepts one; otherwise link to the timer page.
- `✓ Log` for a habit links to the habit-log quick add with the habit preselected.

### Spacedash adaptation (added 2026-11-22)

The mockups predate Spacedash v1 (`.interface-design/system.md`, chosen 2026-11-21, applied in roadmap 109).
They fix layout, copy, and behavior only.
Their colors and fonts are the old neon tokens and do not carry over.
Where a mockup and `system.md` disagree, `system.md` wins.
Build the page with these mappings:

| Mockup element | Spacedash treatment |
|---|---|
| Page shell, title "Sat, Nov 21", day arrows | Frame shell. The page title and subtitle go in the header. Previous and next day are icon-only secondary pills. |
| `+ Plan` | The area's **one primary** (filled a1 pill). |
| `▶ Start` / `✓ Log` on anytime rows | Small secondary pills, or icon-only secondary in dense rows. Not primaries: rule "one primary per area". |
| Budget progress bars | The segmented **progress track** component. |
| Source colors (cyan, lime, violet, amber, pink, gray) | Gone: Spacedash has only a1–a4 and warn. Show the source with its **083 entity icon** in that entity's accent text color, the same mapping the timeline row uses. Don't invent a per-source palette. |
| Planned blocks (dashed outlines) | Dashed 2px outline in a text-safe accent (`--sd-a3t`) with no fill. They are tappable (edit plan), but read as "intention", not "action". |
| Recorded blocks (solid fills) | **Open decision, see below.** Rule 1 reserves bold fills for pressable things. Recorded blocks are tappable (they open the log), but a column of solid blocks reads as information. Recommendation: a `--sd-row` fill plus a 3px solid left edge in the entity accent, with the entity icon and title in sans. Keep bold fills for the buttons. |
| A recorded block still running | Rule 2: an 8px blinking **warn** bar on the block, which grows to "now", with live times in `--sd-warnt`. This is the only blinking element on the page. |
| Red "now" line | `--sd-warn` line with **no blink**. It marks time, not a running item. |
| "Unplanned" dotted outline | A 1px dotted `--sd-sub` outline. |
| Sleep bands (striped) | A `--sd-row` fill with a `--sd-sub` label, no stripes. Revisit after the user sees it. |
| Hour labels and block times | System sans in `--sd-sub`, tabular numerals, per "timeline times are sans". |
| Footer stats | The **KPI** component: a Saira label with an icon over a big number. |
| Mockup C mode switch ("At a time / For a while / Sometime today") | **Button bar** (a joined choice group; the selected segment is a3). |
| Mockup C inputs and the What select | The standard input shape. Choices.js uses the Spacedash restyle; time inputs get a clock icon in the left cap. Changed-field highlighting is unchanged. |
| Delete plan (edit form) | Quiet destructive text, never filled. |

Check phone and desktop, light and dark, and the Ice palette, per "Applying v1 to a screen".

Related changes that landed with Spacedash:

- **Name collision.** Home's activity feed moved to `/app/timeline` (`c7d10d6`), and that page is labelled "timeline" in the primary nav.
  The plan page's section is therefore titled "Day" rather than "Timeline", and the page title stays the date.
- **Nav placement is open (see below).** The primary surfaces in `app/shared.clj` are home, timeline, timers, today, and more on phone.
- **The user schema is also touched by 110** (`110-appearance-on-user.md`, draft).
  Add `wake-time` and `sleep-time` in a separate change from 110's fields, and rebase whichever lands second.

### Manual creation (mockup C)

- `/app/plan/new?day=…` is a custom form:
  - **What:** a single Choices.js select (`data-enhance "choices"`), grouped by source, with recent picks first.
  - **When:** a segmented control with three modes. "For a while" is hidden for point sources.
  - An optional note.
- The form POSTs, writes through `db/mutations.clj`, and **303s back** to `/app/plan?day=…`. It never renders from the pre-write snapshot.
- Edit and delete use the generic `crud-routes` for `plan-item`.
  That also gives a fallback creation path if the custom form slips past Sunday.
- Custom inputs carry `data-original-value`.

### Queries (`db/queries.clj`, all `defnp`)

- `plan-items-for-day [db user-id day]`: equality-bound on `user/id` and `plan-item/day`, then post-filter `deleted-at`. Inline pull is acceptable because equality bounds the match set.
- Recorded rows: reuse `goal-source-records` with `:overlap? true` over the local day `[midnight, next midnight)` in the user's zone.
  `:medication-log` is not a goal source, so add its shape to `goal-source-shapes`, or write a small sibling query in `db/queries.clj`.
  Don't fetch everything and filter.

## Implementation brief (worktree → `dev` → user ships)

Work in a worktree off `dev`.
Before asking the user to run `biff dev`, set unique `PORT` and `NREPL_PORT` values in that worktree's `config.env`, and run `just e2e-install`.
Run `just e2e-shot-series` for a baseline before UI edits.

1. **Schema:** `plan_schema.clj`, and register `:plan-item/id` plus the schema in `schema.clj`. Add the `:local-time` type and `user/wake-time`/`sleep-time`.
2. **Rules:** add the `plan-item` rules to `rules.clj`, with unit tests. Check the API `dry_run` behavior.
3. **Queries:** add `plan-items-for-day`, plus medication-log support for day-window records.
4. **Calc:** `plan/calc.clj`, with unit tests for intersect-intervals, a DST-midnight split, self-overlap merging, overlapping plans on one target, point arrival windows, budgets, and day-only plans.
   Require the new test namespaces in `test/tech/jgood/gleanmo/test.clj`.
5. **App:** `app/plan.clj` with `crud-routes`, `/app/plan`, and `/app/plan/new`.
   Register the routes and `crud-entities` in `app.clj`, add plan-item to the entities dashboard, and add a sidebar link to `/app/plan`.
6. **API:** add `:plan-item` to an `api/access.clj` group. Recommend a new `{:key :planning, :label "Plans", :types [:plan-item]}` group.
   Existing agent tokens then need that grant, so tell the user which token to update.
   Confirm that `/api/v1/openapi.json` and `/types` describe the new type.
7. **Waking-hours setting** on the settings page.
8. **E2E:** add `e2e/scripts/test-plan.ts` and a `"test:plan"` script in `e2e/package.json`.
   Cover adding anchored, budget, and day-only plans, viewing the timeline, and starting a timer from a plan.
   Add `/app/plan` to `test-smoke.ts` and `manifest.ts`.
9. **Validate:** run `just validate`, `just e2e-test-all`, and a series tick before committing.
   Then merge to `dev`, and the user merges `dev` → `main`.
   This needs no prod migration: the entity is new and the user fields are optional.
   No App Platform config change is needed either.

**Cut line if Sunday is tight**, in this order:
1. Drop the waking-hours settings UI and use the defaults.
2. Drop the custom form and rely on generic CRUD plus the API.
3. Drop the footer stats.

The timeline, the anytime list, the API, and the rules are the floor.

## Validation

- [x] Mobile mockups reviewed and decisions recorded in this unit (2026-11-21).
- [ ] `plan-item` follows the `AGENTS.md` new-entity checklist, with `schema/rules.clj` write-time validation.
- [ ] An agent can create, list, update, and delete plans through `/api/v1`; rule violations come back as errors, including on `dry_run`.
- [ ] Unit tests cover the calc cases in step 4.
- [ ] The e2e test `test-plan.ts` passes; `test-smoke.ts` and `manifest.ts` include `/app/plan`.

## Scope

Not included in v0:

- A single composite daily alignment score (never).
- The evening variance-cause tag and the 7–14 day adjust patterns (next slice).
- A plan section on Today (094, mockup B).
- Calendar-event overlay or import (010).
- Templates and recurring plans, which the old Time Align had.
- Adding `:day` to existing log schemas.
- Automatic plan mutation without user confirmation.

## Context

- Interval math and DST midnight splitting: `src/tech/jgood/gleanmo/goals/calc.clj`.
- Shared target vocabulary: `src/tech/jgood/gleanmo/goals/registry.clj`.
- Day-window source reads: `goal-source-records`, `range-scan`, and `overlap-scan` in `src/tech/jgood/gleanmo/db/queries.clj`.
- Write-time rules: `src/tech/jgood/gleanmo/schema/rules.clj`.
- API: `src/tech/jgood/gleanmo/api.clj` and `api/access.clj` (`groups`).
- Old Time Align data model: `jgoodhcg/time-align-mobile` `src/main/time_align_mobile/db.cljs` (periods with `:planned`, buckets, templates).
- Related units: [094-today-plan.md](./094-today-plan.md), [066-unified-timer-page.md](./066-unified-timer-page.md), [036-timer-overlap-metrics.md](./036-timer-overlap-metrics.md), [032-task-activity-logs.md](./032-task-activity-logs.md), [010-calendar.md](./010-calendar.md), and [104-recorded-time-zone.md](./104-recorded-time-zone.md).

## Open Decisions (resolve when resuming, before building)

1. **Math scope (decision 8):** confirm the split, or pull the evening "why" tag into v0.
2. **Recorded-block look under Spacedash:** a `--sd-row` fill with an accent left edge (recommended), or bold accent fills as an exception to rule 1. If it's the exception, record it in the `system.md` Decisions table.
3. **Nav placement of `/app/plan`:**
   - Recommended: put it on the More page and the desktop sidebar's second layer, and add a "Plan" link in the Today and Home shortcuts.
   - Alternative: make it a fifth primary surface. That makes six items in the phone bar, so something would have to move to More.

## Open Questions (after v0)

- How do non-timer commitments (meetings, errands) enter the recorded side without manual timer runs? This ties to 010 and decision 4.
- Can waking hours be derived from sleep or biometric records (056) when they exist, overriding the setting?
- Does the adjust loop need a morning baseline? If so, read it from XTDB history rather than storing a snapshot.

## Notes

- 2026-11-21: Design session.
  The user chose mockup A, shelved B, and approved C.
  On targets: "don't box us out of making something that doesn't have a target or importing calendar events."
  On overlap: "a plan entity can only target one thing, but plan entities can overlap just like project timers can… we just try and take on that wonkiness."
  The user asked whether A copied the old timeline app's style. It didn't: only the old data model was read, and the colors come from Gleanmo's earlier mockups.
- 2026-11-22: Spacedash v1 landed on `dev` (d8bb7af..81b962a).
  Added "Spacedash adaptation" so the mockups' neon colors don't leak into the build, and listed the decisions still open on resume.
  The deadline was Sunday 2026-11-22; the user paused this unit to resume later.
