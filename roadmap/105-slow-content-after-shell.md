---
title: "Slow Content After the Shell"
status: active
description: "The shells from 098 paint fast, but the regions you act on still take 1–5s in prod; attribute each deferred region's cost, rank the regions, and fix the queries behind them"
created: 2026-10-25
updated: 2026-12-02
tags: [performance, xtdb, queries]
priority: high
---

# Slow Content After the Shell

## Intent

[098-perceived-performance.md](./098-perceived-performance.md) did what it set
out to do. Every converted page now answers with a shell in milliseconds. It
deliberately left query internals alone, so the deferred regions still take
as long as the old pages did. Those regions are the ones you act on: goal
progress, running timers, the timeline, recent workout sessions. This unit
finds out which regions are slow and why, ranks them by how much they hold
you up, and fixes the queries behind them.

> "I think recent updates have been the "percieved performance" I think the
> page shells do load relatively quickly so it seemed to accomplish it's goal
> but a lot of actionable information still takes a long time to load and we
> need to identify, prioritize, and address that in the roadmap too."
> — 2026-10-25

This unit takes over the "Slow queries found" list in 098. Earlier home-page
query history stays in
[013-dashboard-performance.md](./013-dashboard-performance.md).

## Baseline (prod, 2026-10-25, SHA 5236231c)

The first prod snapshot after 098 shipped, covering 7 minutes of use. The full
dump is [below](#raw-snapshot-2026-10-25). Each route's handler span mixes
shell and `?full=1` requests (see step 0), so the "full request" column is
inferred from the call count and the min/max.

| Region (page) | Full request, approx. | Where the time goes |
|---|---|---|
| Goal progress (`/app/goals` `#goals-list`) | ~5s each (2 of 4 calls, max 6.14s) | `goal-source-records` 8 calls, 10.13s total, 27ms–4.11s. 098 measured 0.6–2.4s per call. |
| Recent sessions (`/app/exercise/session` idle, `#wk-recent-sessions`) | ~2.4s each (5 of 10 calls) | `sets-for-sessions` 1.10s mean and `lines-for-sets` 856ms mean, for the last 5 sessions only; `recent-sessions-for-user` 279ms |
| Timeline tier (`/app` `#overview-recent`) | ~1.2s | `recent-activity-across-types` 1.18s. `bounded-pmap` 1.11s ≈ `task` 1.10s (min 975ms): the task windowed scan sets the wall on every call, not just cold ones |
| Running timers (inside the timeline tier) | — | `active-timers-for-user` 15 calls, 78.9ms mean, **625ms max**. It should be a sparse-flag lookup |
| Timers start list + recent logs (`/app/timers`) | ~0.37–0.77s | `recent-completed-timer-logs` up to 543ms; one 560ms `all-entities-for-user` (location) |
| Today (`/app/task/today`) | ≤0.68s | `count-tasks-completed-in-range` 6 calls at 53ms mean. Acceptable |

The active workout shell isn't in this snapshot (no active session was
opened). 098 estimated it at ~1.5s, because `lines-for-sets` runs in the
shell there.

## Current baseline (2026-11-11, SHA b41cee67)

User-supplied report from **Performance Dashboard (This Instance)**.
The environment was not independently checked.
This is the same reported instance and SHA as the 2026-11-05 post-deploy baseline.

- Instance: `21af979d-41f1-4fdc-b71f-972e3ae5ab10`
- Git SHA: `b41cee67824dfc8d5596feb8347d6041c6cb4136`
- Total persisted snapshots: **2**
- Latest persisted snapshot: `2026-11-11T14:54:44.054984306Z`
- Live metrics captured: `2026-11-11T14:57:07.022987595Z`
- Live window: since the last persist, approximately **2m 23s**.

The live metrics below are separate from the two persisted snapshots.
This records the supplied report; no persist/reset action was performed for this documentation change.

### Route summary

Values are handler spans, except the final column.
Route labels are preserved because the report does not separate shell requests from full requests.

| Route label | Calls | Mean | Total | Min | Max | Clock total |
|---|---:|---:|---:|---:|---:|---:|
| `get-app-goals-suggestion` | 1 | 11.98s | 11.98s | 11.98s | 11.98s | 11.98s |
| `get-app-goal-uuid` | 2 | 3.84s | 7.67s | 3.64s | 4.04s | 7.67s |
| `get-app-goals` | 6 | 2.95s | 17.73s | 22.75ms | 6.12s | 17.73s |
| `get-app` | 3 | 894.40ms | 2.68s | 8.16ms | 2.25s | 2.68s |
| `get-app-goal-uuid-edit` | 1 | 732.10ms | 732.10ms | 732.10ms | 732.10ms | 732.13ms |
| `get-app-monitoring-performance` | 1 | 492.21ms | 492.21ms | 492.21ms | 492.21ms | 492.31ms |
| `other` | 1 | 5.99s | 5.99s | 5.99s | 5.99s | 5.99s |
| `get-sw-js` | 9 | 52.62ms | 473.60ms | 2.85ms | 438.26ms | 475.26ms |
| `get-vendor-echarts-6-0-0-echarts-min-js` | 1 | 1.65ms | 1.65ms | 1.65ms | 1.65ms | 1.74ms |
| `get-fonts-space-mono-space-mono-400-italic-latin-woff2` | 1 | 731.02µs | 731.02µs | 731.02µs | 731.02µs | 759.29µs |

### Findings and next checks

1. **Goals are the largest observed page wait.**
   `goal-source-records` accounts for 11.95s of the suggestion handler's 11.98s.
   On goal detail, its two calls total 7.56s against 7.67s of handler time.
   On the goals list, its 12 calls total 17.31s against 17.73s of handler time.
   Add step 0's per-source attribution, including suggestion and detail, before selecting a query fix.
2. **The home timeline remains slow.**
   `recent-activity-across-types` takes 1.51s; `bounded-pmap` takes 1.46s, with the `task` span at 1.45s.
   The task scan remains the largest measured branch.
   `habit-log` takes 603.10ms and `meditation-log` takes 474.78ms.
   Check the task query shape after goal-source attribution.
3. **Goal edit needs a separate check.**
   `all-for-user-query` takes 685.86ms within a 732.10ms handler.
   Its nested `all-entities-for-user` takes 685.81ms; `fetch-entities-by-ids` totals 476.50ms.
   Identify the loaded relation and required fields before choosing a targeted query or shared picker improvement.
4. **Timer spikes persist in this sample.**
   Home's `active-timers-for-user` ranges from 1.54ms to 725.24ms across five calls, averaging 167.91ms.
   Cache state and the cause of the spike are unverified.
5. **Metrics persistence also costs time.**
   `other` records a 5.99s handler containing `put-performance-report!` at 4.20s.
   The report does not identify the exact route.
   Keep this observation separate from page-query work; monitoring follow-ups belong in [021](./021-performance.md) and [076](./076-performance-regression-tracking.md).

Span totals include nested work and parallel branches; do not add them to estimate request wall time.
The sample is small, cache state is unknown, and handler aggregates mix request tiers.
These observations identify investigation targets; they do not establish a regression against earlier snapshots.
Workout, Today, and Timers page routes are absent, so this sample cannot assess their current performance.

For the next comparison, record the SHA, instance, persist boundaries, route coverage, and cold/warm state.
Exercise the same pages and distinguish shell/full requests and goal sources.
Retain call counts, ranges, and totals alongside means.
The immediate sequence is step 0 attribution, goal-source investigation, then the home task scan.
The earlier workout priority below is historical; its completed changes and measurements remain under the workout section.

### Supplied live spans

All non-handler spans from the supplied report are retained below.
Handler spans and route clock totals are in the route summary above.
Repeated span labels remain separate rows, as supplied.

```text
Span | Calls | Mean | Total | Min | Max

get-app
calendar-event | 1 | 1.38ms | 1.38ms | 1.38ms | 1.38ms
defn_active-timers-for-user | 5 | 167.91ms | 839.53ms | 1.54ms | 725.24ms
meditation-log | 1 | 474.78ms | 474.78ms | 474.78ms | 474.78ms
reading-log | 1 | 8.61ms | 8.61ms | 8.61ms | 8.61ms
calendar-event | 1 | 8.81ms | 8.81ms | 8.81ms | 8.81ms
defn_direct-sensitivity-clauses | 1 | 20.50µs | 20.50µs | 20.50µs | 20.50µs
defn_recent-activity-across-types | 1 | 1.51s | 1.51s | 1.51s | 1.51s
defn_all-entities-for-user | 1 | 15.26ms | 15.26ms | 15.26ms | 15.26ms
defn_fetch-entities-by-ids | 13 | 1.91ms | 24.85ms | 301ns | 13.19ms
recent-activity-pull | 1 | 13.36ms | 13.36ms | 13.36ms | 13.36ms
defn_resolve-user-settings_1 | 13 | 14.95µs | 194.39µs | 1.28µs | 110.80µs
symptom-episode | 1 | 1.11ms | 1.11ms | 1.11ms | 1.11ms
boulder-session | 1 | 1.23ms | 1.23ms | 1.23ms | 1.23ms
symptom-log | 1 | 2.54ms | 2.54ms | 2.54ms | 2.54ms
mood-log | 1 | 861.43µs | 861.43µs | 861.43µs | 861.43µs
defn_dashboard-upcoming-events | 1 | 15.51ms | 15.51ms | 15.51ms | 15.51ms
defn_resolve-user-settings_2 | 13 | 764.0ns | 9.93µs | 172ns | 1.36µs
defn_pinned-goals-for-user | 5 | 1.53ms | 7.64ms | 334.91µs | 5.51ms
defn_bounded-pmap | 1 | 1.46s | 1.46s | 1.46s | 1.46s
defn_get-user-authz | 3 | 631.63µs | 1.89ms | 424.06µs | 979.61µs
defn_windowed-scan | 13 | 223.02ms | 2.90s | 850.03µs | 1.45s
project-log | 1 | 113.44ms | 113.44ms | 113.44ms | 113.44ms
habit-log | 1 | 603.10ms | 603.10ms | 603.10ms | 603.10ms
exercise-session | 1 | 97.65ms | 97.65ms | 97.65ms | 97.65ms
defn_get-user-settings | 3 | 932.71µs | 2.80ms | 839.59µs | 1.12ms
task | 1 | 1.45s | 1.45s | 1.45s | 1.45s
bm-log | 1 | 47.83ms | 47.83ms | 47.83ms | 47.83ms
defn_resolve-user-settings | 26 | 12.15µs | 315.92µs | 578ns | 113.02µs
defn_get-entity-by-id | 145 | 3.81ms | 552.58ms | 178.04µs | 420.88ms
defn_count-tasks-by-state | 1 | 59.56ms | 59.56ms | 59.56ms | 59.56ms
calendar-event | 1 | 66.18µs | 66.18µs | 66.18µs | 66.18µs
medication-log | 1 | 92.74ms | 92.74ms | 92.74ms | 92.74ms

get-app-goal-uuid
defn_goal-source-records | 2 | 3.78s | 7.56s | 3.55s | 4.00s
defn_fetch-entities-by-ids | 14 | 103.18ms | 1.44s | 213ns | 448.36ms
defn_resolve-user-settings_1 | 4 | 13.47µs | 53.87µs | 5.61µs | 25.56µs
defn_get-entity-for-user | 2 | 2.38ms | 4.77ms | 1.91ms | 2.86ms
defn_resolve-user-settings_2 | 4 | 1.09µs | 4.36µs | 829ns | 1.72µs
defn_pinned-goals-for-user | 2 | 1.13ms | 2.26ms | 747.09µs | 1.51ms
defn_get-user-authz | 2 | 18.46ms | 36.92ms | 2.98ms | 33.94ms
defn_get-user-settings | 2 | 3.56ms | 7.12ms | 2.31ms | 4.81ms
defn_resolve-user-settings | 8 | 9.12µs | 72.97µs | 1.85µs | 26.59µs
defn_get-entity-by-id | 4 | 10.98ms | 43.91ms | 2.30ms | 33.87ms

get-app-goal-uuid-edit
defn_all-entities-for-user | 1 | 685.81ms | 685.81ms | 685.81ms | 685.81ms
defn_fetch-entities-by-ids | 2 | 238.25ms | 476.50ms | 396ns | 476.50ms
defn_resolve-user-settings_1 | 1 | 39.28µs | 39.28µs | 39.28µs | 39.28µs
defn_get-entity-for-user | 1 | 1.28ms | 1.28ms | 1.28ms | 1.28ms
exercise | 1 | 208.88ms | 208.88ms | 208.88ms | 208.88ms
defn_resolve-user-settings_2 | 2 | 946.0ns | 1.89µs | 792ns | 1.10µs
defn_pinned-goals-for-user | 1 | 799.14µs | 799.14µs | 799.14µs | 799.14µs
defn_get-user-authz | 1 | 2.24ms | 2.24ms | 2.24ms | 2.24ms
defn_all-for-user-query | 1 | 685.86ms | 685.86ms | 685.86ms | 685.86ms
defn_get-user-settings | 1 | 5.25ms | 5.25ms | 5.25ms | 5.25ms
defn_resolve-user-settings | 3 | 16.45µs | 49.35µs | 3.56µs | 40.28µs
defn_get-entity-by-id | 3 | 2.68ms | 8.05ms | 617.54µs | 5.23ms

get-app-goals
defn_reading-logs-for-book | 3 | 11.88ms | 35.64ms | 9.14ms | 13.79ms
defn_goal-source-records | 12 | 1.44s | 17.31s | 12.24ms | 4.20s
defn_goals-for-user | 6 | 4.52ms | 27.15ms | 2.01ms | 6.48ms
defn_all-entities-for-user | 6 | 4.48ms | 26.87ms | 1.99ms | 6.41ms
defn_fetch-entities-by-ids | 57 | 39.38ms | 2.24s | 396ns | 508.56ms
defn_resolve-user-settings_1 | 12 | 53.39µs | 640.71µs | 4.45µs | 441.43µs
goal | 6 | 3.16ms | 18.98ms | 1.17ms | 4.66ms
defn_resolve-user-settings_2 | 12 | 878.6666666666666ns | 10.54µs | 463ns | 2.67µs
defn_pinned-goals-for-user | 6 | 1.51ms | 9.05ms | 704.60µs | 4.66ms
defn_get-user-authz | 6 | 1.40ms | 8.39ms | 507.63µs | 4.90ms
defn_get-user-settings | 6 | 4.08ms | 24.50ms | 806.18µs | 11.40ms
defn_resolve-user-settings | 24 | 28.66µs | 687.76µs | 1.47µs | 442.89µs
defn_get-entity-by-id | 12 | 2.69ms | 32.29ms | 500.68µs | 11.34ms

get-app-goals-suggestion
defn_goal-source-records | 1 | 11.95s | 11.95s | 11.95s | 11.95s
defn_fetch-entities-by-ids | 5 | 469.26ms | 2.35s | 422.98ms | 557.99ms
defn_resolve-user-settings | 2 | 7.67µs | 15.34µs | 4.88µs | 10.46µs
defn_resolve-user-settings_1 | 1 | 9.21µs | 9.21µs | 9.21µs | 9.21µs
defn_resolve-user-settings_2 | 1 | 758.0ns | 758.0ns | 758ns | 758ns
defn_get-user-settings | 1 | 1.15ms | 1.15ms | 1.15ms | 1.15ms
defn_get-entity-by-id | 1 | 1.11ms | 1.11ms | 1.11ms | 1.11ms

get-app-monitoring-performance
defn_entity-history-desc | 2 | 455.63µs | 911.26µs | 247.52µs | 663.74µs
defn_fetch-entities-by-ids | 1 | 298.0ns | 298.0ns | 298ns | 298ns
defn_resolve-user-settings_1 | 1 | 23.94µs | 23.94µs | 23.94µs | 23.94µs
defn_resolve-user-settings_2 | 1 | 918.0ns | 918.0ns | 918ns | 918ns
defn_pinned-goals-for-user | 1 | 932.16µs | 932.16µs | 932.16µs | 932.16µs
defn_get-user-authz | 2 | 734.69µs | 1.47ms | 634.63µs | 834.74µs
defn_get-user-settings | 1 | 6.08ms | 6.08ms | 6.08ms | 6.08ms
defn_resolve-user-settings | 2 | 14.50µs | 29.00µs | 4.17µs | 24.83µs
defn_get-entity-by-id | 3 | 2.49ms | 7.48ms | 622.47µs | 6.03ms

other
defn_put-performance-report! | 1 | 4.20s | 4.20s | 4.20s | 4.20s
defn_get-user-authz | 1 | 519.52µs | 519.52µs | 519.52µs | 519.52µs
defn_get-entity-by-id | 2 | 2.34ms | 4.68ms | 512.57µs | 4.17ms
defn_get-user-settings | 1 | 4.21ms | 4.21ms | 4.21ms | 4.21ms
```

## Priorities

Ranked by what you are waiting on to act, weighted by how cheap the first
check is.

0. **Attribute cost to regions (identification, do first).** The handler span
   is per route, so a shell request and its `?full=1` request are averaged
   together. The goals source loop also has no per-source span, so the 4.11s
   call can't be traced to a source.
   - Name the handler span by tier: `get-app-goals` vs `get-app-goals-full`,
     `get-app-full-timeline`, and so on.
   - Wrap each `goal-source-records` call in a span named for its source,
     the way the overview already labels per-type spans
     (`goals/dashboard.clj:191`).

   After one more prod snapshot, the table above can be filled in directly
   rather than inferred.
1. **Workout: `sets-for-sessions` / `lines-for-sets`.** These queries gate
   the active workout shell and make up the whole idle recent-sessions
   region (`workout.clj:97`, `:880`).
   - Hypothesis from this snapshot: the set query costs *more* than the line
     query, although sets are far fewer than lines. That points to both
     scanning everything the user owns through `[?e :user/id user-id]`, with
     the `[?sid ...]` collection never driving the join.
   - Contrast: `exercise-line-records` (`db/queries.clj:1540`) binds only
     `set-id` and checks ownership afterwards.
   - Check: run with `xtdb.query=debug` and read `:triple-clause-var-order`
     and `:join-order`
     ([074-query-shape-audit.md](./074-query-shape-audit.md)).
   - Fix if confirmed: start from the parent id, then keep the user check on
     the fetched docs. User scoping stays; only where it runs moves.
2. **Goal progress: `goal-source-records`.** This is the largest absolute
   wait. It needs step 0's per-source spans before choosing a fix. The
   exercise-line path is a likely suspect (densest type, two-hop
   set → line join). `visible-rows` and the `attr-values` passes are the
   other costs to measure.
3. **Home timeline: the `task` windowed scan.** It takes ~1.1s on every call
   and is the critical path of the parallel fan-out. Find out why the task
   window is so much more expensive than every other type. Candidates: task
   volume in the window, or the scan's sort key. See 013's "a bound clause
   defeats range push-down" finding.
   - Diagnosed 2026-11-15: the sort key is shared across types. The proposed
     selection change and the measured task scan improvement are in
     [Home timeline: union of range scans](#home-timeline-union-of-range-scans-2026-11-15).
4. **Running timers: `active-timers-for-user` spikes.** The max is 625ms
   against a 1.5ms min. Confirm that every timer entity declares `running` and
   that prod docs were backfilled ([071](./071-timer-running-flag.md)). If
   they are, the spike is cold cache and needs no work.
5. **Timers page: `recent-completed-timer-logs`.** It runs up to 543ms.
   Check this only after 1–4.

Carried over from 098's list, not visible in this snapshot (re-check after
step 0):
- `recent-lines-for-user`, ~0.7s, is the active workout's exercise memory.
- `all-entities-for-user` for tasks took ~613ms on Task focus.
- Task focus with `state=any` / `not-done` calls `tasks-by-state` once per
  state, and each call loads every task.
- The exercise-session CRUD list read every session twice, 578–862ms each
  (1.55s request; 2026-11-05).

## Specification

- Step 0 lands first and ships alone, so the next snapshot measures regions.
- Each later item is a separate change with a before/after prod snapshot,
  recorded under Progress with SHA and date.
- Query changes follow AGENTS.md: they stay in `db/queries.clj` under
  `defnp`, use scan-then-pull for list queries, and keep intent-shaped
  public signatures. Verify join order instead of reasoning about it.

## Validation

- [ ] Step 0 deployed; a snapshot shows shell and full handler spans
      separately, and goal-source spans per source
- [ ] Each fixed item has a prod before/after recorded below
- [ ] `just validate` green for each change (read the output)

## Scope

- Query and attribution work only. The shell/skeleton mechanics stay in 098.
- No caching layers until the query shapes have been checked.

## Context

- `src/tech/jgood/gleanmo/db/queries.clj` — `sets-for-sessions` `:1247`,
  `lines-for-sets` `:1266`, `goal-source-records` `:1567`,
  `recent-activity-across-types` `:973`, `windowed-scan` `:376`
- `src/tech/jgood/gleanmo/app/workout.clj`, `goals/dashboard.clj`,
  `app/deferred.clj`
- [098-perceived-performance.md](./098-perceived-performance.md),
  [013-dashboard-performance.md](./013-dashboard-performance.md),
  [021-performance.md](./021-performance.md),
  [074-query-shape-audit.md](./074-query-shape-audit.md),
  [076-performance-regression-tracking.md](./076-performance-regression-tracking.md)

## Home timeline: union of range scans (2026-11-15)

Guidance for priority 3. This comes from reading the code against the
2026-11-11 snapshot. None of it is measured yet; the checks at the end come
first.

### What the timeline is for

> "The timeline is meant to be a quick reference for me to get back to
> somethign I just made or changed or is configured to be relevant at a time
> near "now"."
> — 2026-11-15

A task can therefore belong on home for four reasons: created or edited
recently, finished recently, due near today, or focused near today.

### Why the task scan is the wall

`recent-activity-order-keys` (`app/overview.clj:36`) has no `"task"` entry, so
the task scan falls back to `::sm/created-at`. `build-windowed-scan-query`
(`db/queries.clj:342`) lets the range drive and filters user and type on the
returned tuples. For the other twelve types that works, because the sort key
is a domain field only that type carries (`:habit-log/timestamp`), so the
attribute's index works as a per-type index. `::sm/created-at` is on every
document, so the task scan walks every document of every type written in the
90-day window (exercise lines, sets, Cronometer imports) and discards almost
all of them. That accounts for the ~0.84s minimum.

It's also wrong, not just slow. `task-anchor` (`app/overview.clj:198`) places a
task at `done-at`, then `due-on`, then `focus-date`. Selection still uses
`created-at`, so a task created four months ago and finished today never
enters the window.

### Scan-shape rules

XTDB 1.x has no tables and no composite indexes. Each attribute has its own
value-sorted index. A range seeks into the index of the attribute it compares
and reads forward, and it prunes only if that attribute drives the join.
Clause order in `:where` doesn't pick the driver. The planner reorders by
estimated cardinality, and a bound equality (constant or `:in` value) looks
selective, so it wins. To make a range drive, leave user and type unbound
(output variables) and filter the tuples afterwards. Keep the user filter;
only where it runs changes. With one user, `[?e :user/id me]` matches the
whole database, so letting it drive is a full scan.

- **A question about one type in a time range** ranges over a domain field
  that type owns.
- **A question about all types** ("what did I touch recently") ranges over a
  universal attribute, scanned **once**, with the tuples sent to their types
  in Clojure.
- **Never** a per-type query ranging over a universal attribute. That is
  this bug: one walk of every recent write per type.

Universal attributes (`:user/id`, `::sm/type`, `::sm/created-at`, sparse
`::sm/deleted-at`) are still right for identity, ownership, generic CRUD code
and sparse flags. Don't add per-type copies of them to fake an index.
`:task/created-at` was considered and rejected: it would duplicate
`::sm/created-at`, need a prod backfill, and keep the selection mismatch above.

### Design

Home's timeline becomes a union of range scans:

| Scan | Runs | Catches | Window |
|---|---|---|---|
| `::sm/created-at >= since` | once, all types | anything just made | days, not 90 |
| `::sm/edited-at >= since` (phase 2) | once, all types | anything just changed | days |
| Existing per-type domain keys (`:habit-log/timestamp`, `:project-log/beginning`, …) | per type, unchanged | activity that happened near now | current |
| `:task/done-at >= since` | task only | finished recently | days |
| `:task/due-on`, `:task/focus-date` in `[today-N, today+N]` | task only | scheduled near now | days on both sides of today |

1. Run the scans index-only (`[?e ?sort ?user ?type]`, no pull).
2. Keep tuples for this user whose type is a timeline type.
3. Deduplicate by id, keeping **which scan matched and its time**. A habit
   log made today comes back from its own scan and from `created-at`.
4. Sort, cut to the page, then one `fetch-entities-by-ids`.
5. Place each item on the timeline at the time it matched on, not the
   generic `task-anchor` order. Otherwise a task edited today with a due date
   next month shows up under next month.

Notes:

- `due-on` and `focus-date` are `:local-date`. `since`/`until` must be
  `LocalDate`s in the user's zone, or the range silently matches nothing
  (`windowed-scan` docstring).
- The shared `created-at` scan is the same walk that costs ~0.84s today. It
  becomes cheap only because it runs once and its window shrinks to days. At
  90 days it would just move the wall.
- Drop `"task"`'s fallback to `::sm/created-at`. No type should fall back
  to a universal key.
- The scans stay in `db/queries.clj` under `defnp`, each with its own span,
  behind an intent-shaped public function (`:since`, `:limit`, the reasons
  wanted). How it's built from scans is a private detail.

### Phase 2: `::sm/edited-at`

Nothing records when a document last changed. Edit time exists only as
`tx-time` in entity history (`db/queries.clj:1128`), which is per entity and
can't be range-scanned across documents. "Recently changed" needs an
attribute:

- Set `::sm/edited-at` on every write in `db/mutations.clj`, creation
  included, so it also covers "created". The `created-at` scan may then be
  dropped.
- This is a real domain fact you want shown, not an index workaround, so it
  is allowed under the AGENTS.md rule against invented index attributes.
- It's accretive: optional in every schema, no backfill. Old documents gain it
  on their next edit. Schemas are `:closed true`, and 23 schema files list
  `::sm/created-at` explicitly, so each needs the new optional field.
- Universal versus per-type is a measurement call. Start universal with a
  short window. If bulk writes (Cronometer imports, workout lines) make the
  single scan slow, use per-type `edited-at` only on timeline types.

### Check before building

- `xt/attribute-stats` for `::sm/created-at`, `:task/done-at`,
  `:task/due-on`, `:task/focus-date`.
- Documents written per day by type, especially on Cronometer import days.
  This sets the shared scan's window and decides universal versus per-type
  for `edited-at`.
- `-Dorg.slf4j.simpleLogger.log.xtdb.query=debug` on each new scan, confirming
  the range attribute drives (`:join-order`), per
  [074-query-shape-audit.md](./074-query-shape-audit.md).
- A prod before/after snapshot, per the Specification above.

### Out of scope here

- Shrinking the other per-type windows from 90 days, and the fan-out
  concurrency of 3. Revisit once the task wall is gone.
- Carrying the time zone in ctx (141 `get-entity-by-id` calls per home load)
  and the `active-timers-for-user` ordering are separate items.

### Task scan on `/app/timeline` (2026-12-02)

`fetch-overview-items` still selects tasks by `::sm/created-at` over 90 days.
`task-anchor` still places selected tasks by completion, due date, or focus date.
The change binds task type and owner in the index scan and keeps the same
creation cutoff and projected tuples. The merged read keeps its existing
ordering, pull limits, visibility filters, and sparse-window fallback.
The union design above remains a separate selection decision.

The deterministic in-memory fixture has 57,861 application documents.
The primary owner has 40,000 recent unrelated writes, 6,000 older tasks,
120 recent tasks, 100 habit logs, and 11 edge-case documents.
The second owner has 10,000 recent unrelated writes, 1,500 older tasks,
30 recent tasks, and 100 habit logs.
The unrelated writes model exercise lines, sets, and nutrition days.
The clock is fixed at `2026-12-02T12:00:00Z`.
XTDB reported 57,861 creation dates and 7,660 task labels.
The benchmark waits for attribute statistics before planning its queries.
See [the benchmark commands](../dev/benchmarks/README.md#timeline-task-scan).

XTDB debug logs confirmed both plans.

| Plan | `:triple-clause-var-order` | Index reads |
| --- | --- | --- |
| Before | `[since ?sort ?e ?scan-user]` | `:ave ?sort ?e` seeks the shared creation index. `:aev ?e ?scan-user` looks up each owner. Clojure filters owner and type after the query. |
| After | `[since scan-user scan-type ?e ?sort]` | `:ave scan-type ?e` and `:ave scan-user ?e` intersect entity IDs. `:aev ?e ?sort` checks the creation cutoff for those tasks. |

The old plan walks 50,358 recent creation rows in this fixture.
The new plan checks creation dates on 6,130 tasks owned by the primary user.
Its cost depends on task history, so the gain depends on the mix of tasks and
recent unrelated writes.

Wall time in milliseconds on macOS arm64 with Java 25, measured in two
alternating before/after pairs. Each process takes the first sample, runs two
warmups, then takes nine timed samples. The table reports the warm median and
maximum. Seeding and debug logging are outside the samples.

| Case | Before median / max (pair 1) | After median / max (pair 1) | Before median / max (pair 2) | After median / max (pair 2) |
| --- | ---: | ---: | ---: | ---: |
| Task window scan | 547 / 626 | 40 / 70 | 565 / 645 | 47 / 59 |
| Merged activity read | 558 / 580 | 45 / 58 | 581 / 602 | 40 / 59 |

Task scan median CPU time fell from 525 and 546 ms to 40 and 45 ms.
The merged read uses worker threads, so its calling-thread CPU time is
excluded from the comparison. These are in-memory query measurements.

The ordered hashes matched for the 128 task tuples (`-579484306`) and the
57 documents in the merged result (`2105719133`).
The full window matched with sensitive data hidden (224 documents) and shown
(226), and for the second owner (130).
The fixture checks the inclusive cutoff, future and old task exclusion,
soft deletion, direct and related sensitivity, owner isolation, and a page
cut through three tasks with the same creation time.
Both runs returned the same two tied tasks on that page and an empty result
for an empty window.

## Workout screen (2026-11-02)

Done ahead of step 0, because a prod snapshot of the screen itself made
attribution unnecessary for it. Priority 1 and the carried-over
`recent-lines-for-user` item, plus the exercise list, which neither list had.

> "Why does it take so long to load the workout interface after I press start
> session?" — 2026-11-02

### Prod baseline (SHA f50d0fc6, 2026-11-02T14:57Z)

One idle load, Start session, one active load. Raw dashboard below, under
"Raw snapshot (2026-11-02)".

| Request | Wall | Where it went |
|---|---|---|
| `POST /session/start` | 285ms | `create-entity!` 267ms. Not the problem |
| Active shell, fresh session | ~2.7s (8.43s total − 5.67s − 47ms) | `recent-lines-for-user` 1.17s (`windowed-scan` 1.12s); exercise list `all-for-user-query` 687–797ms; `active-timers-for-user` up to 593ms (min 11ms, cold) |
| Idle `?full=1` (recent sessions) | 5.67s | `sets-for-sessions` 2.19s, `lines-for-sets` 2.13s, `recent-sessions-for-user` 692ms |
| `sets-for-session` (one session, scalar id) | 1.6ms | Already fine |

Findings:

- A session with no lines held the whole page for the exercise memory,
  because the form's default exercise comes from it (098 accepted ~0.7s).
  That is the state straight after Start session, and through the first set.
- The memory scanned `::sm/created-at`, which every type carries: a 120-day
  window is everything the user created in 120 days, not their lines.
- The log form read the exercise list twice: once for the screen, once
  inside the shared picker (`relation-options`). Each read fetched every
  exercise document; the scan itself is cheap (12ms locally), the document
  fetch is not.
- 105's hypothesis for the set/line reads holds: with `[?e :user/id user-id]`
  in the query the `[?sid ...]` collection never drove the join. The scalar
  `sets-for-session` was fast because a scalar is a literal.

### Second prod baseline (SHA f50d0fc6, 2026-11-04T23:32Z)

Taken just before the deploy, still on the pre-change SHA. This run covers the
active-with-lines case the 11-02 baseline missed. Live metrics ran from the
23:28:35Z persist to 23:32:35Z. Activity: workout use with sets started,
stopped and restarted and one line logged, plus Home, Timers, Today and this
dashboard. The raw dump is below, under "Raw snapshot (2026-11-04)".

| Request | Wall | Where it went |
|---|---|---|
| Active session with lines, 10 requests (shell + `?full=1`) | 4.18–6.09s each, 5.06s mean | `lines-for-sets` on **every** request: 10 calls, 2.69–3.05s, from `sets-for-session` ids (2.6ms). Exercise list read twice per request: `all-for-user-query` 20 calls, 624ms mean, 786ms max. Full requests also pay `recent-lines-for-user`, 5 calls at 1.44–1.59s (`windowed-scan` 0.83–1.57s) |
| `POST …/set/start`, `…/line` | 245ms, 265ms | `create-entity!` ~240ms. Unchanged by the commit |
| `POST …/set/stop`, `…/restart` | 393ms, **1.67s** | `update-entity!` 384ms and 1.64s. A single write outlier, outside this change |
| Idle recent sessions | — | Not loaded in this window; `sets-for-sessions` absent |

Reading: the shell with lines costs ~4.2s (lines 2.9s plus two exercise-list
reads at 0.6s each), and `?full=1` adds the ~1.5s memory. That fits the 4.18s
minimum and 6.09s maximum. All three costs are targets of the 2026-11-02
change: parent-driven `lines-for-sets`, `exercise-labels-for-user` read once,
and the set-recency memory. Compared with 11-02, `lines-for-sets` with the
same un-driven collection went from 2.13s to 2.89s mean, and
`recent-lines-for-user` from 1.17s to 1.48s.

The same window, for regions this change does not touch (next to the
2026-10-25 baseline):

| Region | 2026-10-25 (5236231c) | 2026-11-04 (f50d0fc6) |
|---|---|---|
| Home timeline `recent-activity-across-types` | 1.18s mean (1.05–1.25s, 3 calls) | 2.38s (1 call) |
| …`task` windowed scan / `bounded-pmap` | ~1.10s / 1.11s mean | 1.68s / 1.69s; `habit-log` 674ms, `bm-log` 664ms |
| `active-timers-for-user` on Home | 78.9ms mean, 625ms max (15) | 183ms mean, 682ms max (5) |
| Timers `recent-completed-timer-logs` | 17ms–543ms (9) | 25ms–696ms (3) |
| Today handler | ≤677ms | 1.41s max (2 calls) |
| …`count-tasks-completed-all-time` | 25–35ms (3) | 802ms (1) |
| …`count-tasks-completed-in-range` | 26–77ms (6) | 39–239ms (2) |
| Persist `put-performance-report!` | 932ms | 6.67s (11-02: 5.78s) |

These are single calls in a 4-minute window, so cold cache can't be ruled
out. Even so, every untouched region came in slower than on 10-25, and the
persist went from under 1s to 6–7s across two snapshots. Watch both in the
post-deploy snapshot: if they stay high, the cause is something
instance-wide (data growth, Postgres latency) rather than these queries.

### Change

All query work is in `db/queries.clj`, scoped to functions only the workout
screen calls (`app/workout.clj` is their only caller). No shared query changed.

- **Shell.** A session with no lines renders the log form as a skeleton
  (`#wk-log-region`) and reads neither the exercise list nor the memory; the
  existing loader fills it with `#wk-memory` from `?full=1`. With lines, the
  shell keeps the form and defers only the memory, as before.
- **`recent-lines-for-user`** follows set recency: windowed scan of
  `exercise-set/beginning` (type-specific, range-driven), then lines read
  parent-driven by set id in chunks until the sample is full. Ordered newest
  set first, newest line first within a set — a set described afterwards
  counts as when it happened.
- **`exercise-labels-for-user`** (new): ids and labels from the attribute
  index, no document fetch. The shared picker takes them through a new
  optional `:options` on `inputs/inline-create-select`; every other picker
  still reads its own.
- **`sets-for-sessions`, `lines-for-sets`**: parent-driven (only the parent
  clause in the query), owner and deletion checked on the pulled documents.
- **`recent-sessions-for-user`**: attribute-driven on
  `exercise-session/beginning` with `:user/id` as an output variable.

Join orders checked with `xtdb.query=debug`: the set window seeks
`:ave ?sort ?e`; child reads `:ave ?parent ?e`; the exercise and session
lists enumerate ?e from their own attribute (~800 and ~600 estimated rows,
against ~65k docs carrying `:user/id`).

### Local benchmark

`dev/benchmarks/workout.clj`, in-memory node, 65,601 synthetic docs
(400 exercises, 500 sessions × 8 sets × 3 lines, 40k unrelated docs inside
the window, plus a second user). Median of 7; no network or Postgres, so the
document-fetch share of prod cost does not show. Memory fingerprint identical
before and after.

| Case | Before | After |
|---|---|---|
| `exercise-memory` | 540ms | 20ms |
| `exercise-list` | 12ms | 4.4ms |
| `recent-sessions` | 110ms | 7.2ms |
| Active shell, fresh session | 653ms | 0.8ms |
| Active full, fresh session | 571ms | 21ms |
| `new-line-fragment` | 554ms | 16ms |

### Prod comparison (SHA b41cee67, 2026-11-05T14:05Z)

The first snapshot after the deploy. Between f50d0fc6 and b41cee67, b831f424
is the only commit that touches `src/`, `resources/`, `deps.edn` or the
`Dockerfile`. The rest are roadmap and tooling changes, so the differences
below come from this change. Live metrics cover 14:01:52Z to 14:05:34Z on a
fresh instance (21af979d…). Activity, read from the routes: the workout
screen (18 requests, recent sessions loaded 4 times), Start session twice,
start and stop a set, log a line, End session twice, the session summary, the
exercise-session CRUD list plus one edit and one delete, Home three times
(shell + full), Timers, a project-log timer start and edit, new habit-log and
medication-log entries, and this dashboard. Goals and Today were not loaded.
The raw dump is below, under "Raw snapshot (2026-11-05)".

The handler span still mixes shell and `?full=1` requests (step 0), so these
figures are per query plus the handler's range.

| Workout cost | Before (11-02 / 11-04) | After (11-05) | Expected |
|---|---|---|---|
| `get-app-exercise-session` handler | 47ms–5.67s / 4.18–6.09s, 5.06s mean | **13ms–571ms, 209ms mean** (18 calls) | well under 1s with lines |
| `lines-for-sets` | 2.13s / 2.69–3.05s | **3.5ms mean, 18ms max** (14) | parent-driven |
| `sets-for-sessions` | 2.19s (1) / 1.10s mean on 10-25 | **4.2ms mean, 7.3ms max** (4) | — |
| `recent-sessions-for-user` | 692ms / 279ms mean on 10-25 | 48–473ms, 253ms mean (4) | under 0.5s |
| `recent-lines-for-user` (memory) | 1.17s / 1.44–1.59s | 36–490ms, 168ms mean (5) | low hundreds of ms |
| …its `windowed-scan` | 1.12s / 0.83–1.57s | 19–90ms, 38ms mean | — |
| Exercise list | `all-for-user-query` ×2 per request, 624ms mean | `exercise-labels-for-user` once per request, 8.8–38ms (6) | read once from the index |
| `active-timers-for-user` on the page | 5–593ms | 3.3ms–447ms, 51ms mean (18) | untouched |
| `sets-for-session`, summary page | 1.6–3.7ms | 0.3–22ms; summary 18ms total | untouched |

**Subjective production feedback (2026-11-05).**
The app owner reported a noteworthy subjective improvement in the workout session experience while using their own production account.
This qualitative feedback complements the measured request timings above.

Reading:

- The active session with lines went from 4–6s per request to under 0.6s at
  the worst. `lines-for-sets` fell by about 800x, and the double
  exercise-list read is gone: no `all-entities-for-user` call appears under
  the workout route.
- Every expectation is met on its maximum. Recent sessions peaked at 473ms,
  under the 0.5s target. The memory's mean is 168ms, in the low hundreds.
- The maxima cluster: `recent-lines-for-user` at 490ms, `recent-sessions` at
  473ms, `active-timers` at 447ms and `fetch-entities-by-ids` at 438ms. That
  looks like one or two slow requests on a fresh instance, not a steady cost;
  the means are a third of these figures. Prod gains fall short of the local
  benchmark: the memory improved ~9x here against 27x locally, and recent
  sessions ~3x (against 11-02) against 15x. The likely gap is document
  fetches over the network, which the in-memory benchmark leaves out.
- Writes didn't change and aren't part of this unit: `create-entity!`
  232–359ms and `update-entity!` 285–354ms, the same as on 11-02 and 11-04.
  Each write costs a quarter- to a third-second floor. The 1.64s restart
  outlier from 11-04 didn't recur (no restart in this window).

New, outside the workout screen:

- The generic exercise-session CRUD list (`/app/crud/exercise-session`) took
  1.55s. That is `all-for-user-query` 578–862ms, called twice, reading every
  session document. It's the CRUD list's fetch-all, not a workout query. Add
  it to the carried-over list.
- `/app/monitoring/performance` renders in 552–694ms against about 50ms of
  queries (11-04: 706ms; 10-25: 100ms). The extra time is outside the
  queries, likely rendering. Low priority, because only this page pays it.

The untouched regions next to the two earlier baselines:

| Region | 2026-10-25 | 2026-11-04 | 2026-11-05 (b41cee67) |
|---|---|---|---|
| Home `recent-activity-across-types` | 1.18s mean (3) | 2.38s (1) | 1.28s mean, 1.01–1.55s (2) |
| …`task` windowed scan / `bounded-pmap` | ~1.10s / 1.11s | 1.68s / 1.69s | 1.14s / 1.14s mean (0.90–1.37s) |
| …`habit-log` / `bm-log` | 226ms / 67ms mean | 674ms / 664ms | 228ms / 104ms mean |
| `active-timers-for-user` on Home | 78.9ms mean, 625ms max (15) | 183ms, 682ms max (5) | 160ms mean, 482ms max (10) |
| Timers `recent-completed-timer-logs` | 17–543ms, 97ms mean (9) | 25–696ms (3) | 20–649ms, 163ms mean (9) |
| Persist `put-performance-report!` | 932ms | 6.67s | 3.12s |

The 11-04 readings came back down to roughly 10-25 levels. That points to
11-04 being a transient (cold cache or Postgres latency), not data growth.
`task` is still the wall on the home timeline at ~1.1s (priority 3), as it was
on 10-25. `active-timers-for-user` still spikes to 380–480ms on each route
(Home, workout and Timers), across three snapshots on three instances.
Priority 4's "cold cache, no work" exit looks less likely. The persist is
still 3x its 10-25 cost.

## Goal sources and step 0 (2026-11-18, local only, uncommitted)

An unattended overnight run. Nothing was deployed, so there is no prod
before/after yet. All numbers are local.

### Data

A copy of the main checkout's local dev storage (RocksDB, 93,084 docs; last
written 2026-11-02), opened in this worktree. No process held its lock. The
measured user has the imported workout history: 2,581 exercise sessions,
10,227 sets and 10,229 lines from 2021-04 to 2026-11, plus 684 boulder
attempts. Their local goals are 4 exercise-line rep goals, a reading duration
goal, a book completion and a habit goal. Habit, project, meditation and
reading logs are sparse locally (under 10 per year), so those sources can't
show slowness here.

### Ranking

From the 2026-11-11 prod spans, code reading, and local timings.

| Rank | Region | Prod (2026-11-11) | Local (before) | Cause | Tonight |
|---|---|---|---|---|---|
| 1 | Goals: list, detail, suggestion (`goal-source-records`) | 1.44s mean / 4.20s max per call; 11.95s on suggestion | exercise-line, 365 days: ~190ms; 5 years: ~2.0s; dashboard ~330ms | CPU in `visible-rows`, plus the same documents fetched twice (below) | Fixed |
| 2 | Home timeline, `task` windowed scan | 1.45s (wall of the fan-out) | 29ms | Range over universal `::sm/created-at` (see 2026-11-15 section). Locally only ~3.6k docs were created in the last 90 days, so it can't reproduce | Not changed: the planned fix changes which tasks show |
| 3 | Goal edit, exercise picker (`all-for-user-query`) | 686ms | not measured | Fetches every exercise document; the workout screen already has the index-only `exercise-labels-for-user` | Not changed |
| 4 | `active-timers-for-user` spikes | 1.5–725ms | ~1ms | Unknown; local can't reproduce | Not changed |
| 5 | Timers `recent-completed-timer-logs` | 20–649ms (11-05) | not measured | — | Not changed |

Why goals were slow (measured on the local copy):

- `visible-rows` checks each row and every ancestor. For each document visit
  it called `goal-parent-ids`, which re-parsed the entity schema with
  `extract-relationship-fields` (input names and labels with string splits
  for every field): ~22µs a call. Rows share ancestors and nothing was
  cached, so a 5-year exercise-line read made ~87k calls.
- Exercise lines ran `visible-rows` twice: once for sets, once for lines.
  The second pass fetched every set and session again. That was ~32k document
  fetches where ~21k are needed. In prod, document fetches go to the Postgres
  document store over the network, so this share is likely bigger there.
- After the pull, 1–4 extra index queries (`attr-values`) re-read the end,
  attempts, reps, weight, unit and duration that were already on the pulled
  documents.
- The 11-11 suggestion span fits an exercise-line source: 5
  `fetch-entities-by-ids` calls (lines, sets, sessions, each pass) and ~9.6s
  outside the fetches.

### Change

All in `db/queries.clj`, private helpers of `goal-source-records` and
`reading-logs-for-book`; public signatures are unchanged.

- `relation-field-keys`: an entity schema's relationship keys, parsed once
  per schema value (memoized; keyed by the value, so a reloaded schema gets a
  new entry).
- `with-ancestors` + `keep-visible` replace the body of `visible-rows`. Each
  document's own check (owner, live, sensitive, archived) and parent ids are
  computed once; the ancestor walk is unchanged and only reads them.
  `with-ancestors` takes the documents already known, so the line pass reuses
  the set pass's sets and sessions.
- Readers take the end and measured values from the pulled documents.
  `attr-values` is removed.
- Step 0, goals half: `goal-source-records` wraps its work in a span named
  `goal-source-<source>` (the dashboard drops keyword namespaces, hence the
  prefix).
- Step 0, tier half: `observability/wrap-request-profiling` keys `?full=1`
  requests as `<route>-full`, and `?full=1&tier=<t>` as `<route>-full-<t>`.
  It reads the raw query string with patterns (params are not parsed that far
  out); odd tier values fall back to `-full`. The route-key cap still applies.

### Local before/after

`dev/benchmarks/slow_content.clj` (see `dev/benchmarks/README.md`), the same
copied storage, `now` fixed at 2026-11-18T12:00Z. Before = HEAD 7aeb5ce's
`queries.clj` first on the classpath. Three alternating before/after rounds,
median of 9 each; the machine was loaded (load average up to 22 from another
job), so each cell gives the three medians. The result fingerprint was the
same before and after in every case and round.

| Case | Before (ms) | After (ms) |
|---|---|---|
| exercise-line, 365 days (the suggestion's window) | 179 / 192 / 199 | 45 / 50 / 41 |
| exercise-line, 5 years | 2013 / 2208 / 1962 | 448 / 522 / 444 |
| exercise-line, 5 years, first call | 2484 / 2736 / 2782 | 1433 / 931 / 807 |
| exercise-session, 5 years | 347 / 142 / 118 | 58 / 64 / 56 |
| boulder-attempt, 5 years | 222 / 89 / 76 | 22 / 29 / 23 |
| Goals dashboard (the user's 7 local goals) | 868 / 381 / 332 | 84 / 100 / 86 |

A warm breakdown of the 5-year exercise-line read after the change: 448ms
total; document fetches 261ms for 20,868 docs; `range-scan` 83ms; the
visibility walk 15ms.

Expectation for prod: the CPU share should go almost to zero and the
exercise-line fetches should drop by about a third. Local gives ~4x. Prod's
gain depends on how much of its cost is document fetch latency, which this
benchmark can't show. Check the per-source spans in the first snapshot after
deploy.

### Not done

- The home task scan. The 2026-11-15 design changes which tasks show, and
  it needs prod `attribute-stats` first.
- Pulling full line documents only to check ownership. An index-only owner
  and deleted check for lines could cut the remaining fetches. Measure in
  prod first.

## Progress

- Completed: baseline recorded (2026-10-25)
- Completed: workout screen — fresh-session shell defers the log form;
  memory, exercise list, sets/lines and recent sessions rewritten (2026-11-02,
  local benchmark above)
- Completed: second pre-deploy prod baseline covering the active session with
  lines and the untouched regions (2026-11-04, SHA f50d0fc6)
- Completed: post-deploy prod comparison for the workout screen (2026-11-05,
  SHA b41cee67). Workout requests fell from 4–6s to 13–571ms, and every
  expectation was met. Untouched regions are back near 10-25 levels.
- Completed (local, uncommitted): step 0 code — `-full`/`-full-<tier>`
  handler keys and `goal-source-<source>` spans, with tests (2026-11-18)
- Completed (local, uncommitted): goal-source reads — schema parsed once,
  per-document checks once, set/session fetches shared, measured values from
  pulled docs. Local copy of dev data: exercise-line 365 days ~190ms → ~45ms,
  5 years ~2.0s → ~0.47s, goals dashboard ~330ms → ~90ms; identical results.
  `just validate` green: 265 tests, 0 failures (2026-11-18)
- Next action: review and commit, deploy, then take a prod snapshot that
  opens Goals (list, a detail, a suggestion) and Home, to fill the step 0
  table and get the goals prod before/after

## Raw snapshot (2026-11-05)

<details>
<summary>Performance dashboard, live metrics at 2026-11-05T14:05:34Z (instance 21af979d…, SHA b41cee67) — first snapshot after the 2026-11-02 workout change deployed</summary>

```
Performance Dashboard (This Instance)
INSTANCE
21af979d-41f1-4fdc-b71f-972e3ae5ab10
GIT SHA
b41cee67824dfc8d5596feb8347d6041c6cb4136
TOTAL SNAPSHOTS
1
LATEST SNAPSHOT
2026-11-05T14:01:52.036622880Z
Persist & Reset Metrics
Live Metrics (since last persist)
Snapshot taken at 2026-11-05T14:05:34.775504979Z.

get-app

Span                                                       Calls       Mean      Total        Min        Max
calendar-event                                                 2   242.16ms   484.32ms     2.07ms   482.25ms
defn_active-timers-for-user                                   10   160.21ms      1.60s     4.28ms   482.13ms
meditation-log                                                 2    34.03ms    68.06ms     9.19ms    58.86ms
reading-log                                                    2     8.36ms    16.71ms     6.82ms     9.90ms
calendar-event                                                 2     8.52ms    17.04ms     6.83ms    10.22ms
defn_direct-sensitivity-clauses                                2   135.43µs   270.87µs    25.70µs   245.17µs
defn_recent-activity-across-types                              2      1.28s      2.56s      1.01s      1.55s
defn_all-entities-for-user                                     2    22.63ms    45.27ms    13.98ms    31.28ms
defn_fetch-entities-by-ids                                    26     6.67ms   173.37ms      369ns   113.27ms
recent-activity-pull                                           2    65.69ms   131.38ms    18.06ms   113.32ms
defn_resolve-user-settings_1                                  26     8.96µs   232.84µs     1.62µs    69.93µs
symptom-episode                                                2     1.99ms     3.97ms   777.93µs     3.20ms
boulder-session                                                2     1.38ms     2.76ms     1.25ms     1.52ms
symptom-log                                                    2     5.97ms    11.94ms     4.17ms     7.77ms
mood-log                                                       2     1.85ms     3.70ms     1.07ms     2.63ms
defn_dashboard-upcoming-events                                 2    22.75ms    45.50ms    14.11ms    31.39ms
defn_resolve-user-settings_2                                  26     1.12µs    29.15µs      167ns    12.09µs
defn_pinned-goals-for-user                                    10   802.88µs     8.03ms   563.92µs     1.32ms
defn_bounded-pmap                                              2      1.14s      2.28s   904.50ms      1.38s
defn_get-user-authz                                            6   747.38µs     4.48ms   563.27µs   973.91µs
defn_windowed-scan                                            26   179.92ms      4.68s   768.52µs      1.37s
project-log                                                    2   366.39ms   732.77ms   116.95ms   615.82ms
habit-log                                                      2   228.47ms   456.94ms   108.39ms   348.55ms
exercise-session                                               2   110.40ms   220.80ms    97.16ms   123.64ms
defn_get-user-settings                                         6     1.42ms     8.49ms     1.08ms     2.07ms
task                                                           2      1.14s      2.27s   901.73ms      1.37s
bm-log                                                         2   104.49ms   208.97ms    18.57ms   190.40ms
defn_resolve-user-settings                                    52     6.86µs   356.48µs      688ns    71.19µs
defn_get-entity-by-id                                        280     4.47ms      1.25s   256.34µs   472.14ms
handler                                                        6   732.53ms      4.40s     9.65ms      2.58s
defn_count-tasks-by-state                                      2    33.71ms    67.42ms     8.54ms    58.88ms
calendar-event                                                 2   151.64µs   303.28µs   148.52µs   154.75µs
medication-log                                                 2    96.79ms   193.58ms    87.86ms   105.72ms
Clock total: 4.40s
get-app-crud-exercise-session

Span                                                       Calls       Mean      Total        Min        Max
defn_all-entities-for-user                                     2   719.51ms      1.44s   577.33ms   861.68ms
defn_fetch-entities-by-ids                                     9    14.16ms   127.40ms      889ns    43.32ms
defn_resolve-user-settings_1                                   1   113.63µs   113.63µs   113.63µs   113.63µs
defn_resolve-user-settings_2                                   3     1.45µs     4.35µs      902ns     2.00µs
defn_pinned-goals-for-user                                     1     3.78ms     3.78ms     3.78ms     3.78ms
defn_get-user-authz                                            1     4.10ms     4.10ms     4.10ms     4.10ms
defn_all-for-user-query                                        2   719.80ms      1.44s   577.64ms   861.95ms
exercise-session                                               2   650.59ms      1.30s   538.93ms   762.25ms
defn_get-user-settings                                         1     1.15ms     1.15ms     1.15ms     1.15ms
defn_resolve-user-settings                                     4    33.58µs   134.30µs     3.64µs   116.04µs
defn_get-entity-by-id                                         17     3.98ms    67.69ms   498.04µs    44.08ms
handler                                                        1      1.55s      1.55s      1.55s      1.55s
exercise-session                                               2   440.50µs   881.00µs   239.31µs   641.69µs
Clock total: 1.55s
get-app-crud-form-exercise-session-edit-uuid

Span                                                       Calls       Mean      Total        Min        Max
defn_fetch-entities-by-ids                                     1    569.0ns    569.0ns      569ns      569ns
defn_distinct-field-values                                     1   837.75µs   837.75µs   837.75µs   837.75µs
defn_resolve-user-settings_1                                   1     5.02µs     5.02µs     5.02µs     5.02µs
defn_get-entity-for-user                                       1     1.05ms     1.05ms     1.05ms     1.05ms
defn_resolve-user-settings_2                                   1    708.0ns    708.0ns      708ns      708ns
defn_pinned-goals-for-user                                     1   335.09µs   335.09µs   335.09µs   335.09µs
defn_get-user-authz                                            1   410.63µs   410.63µs   410.63µs   410.63µs
defn_get-user-settings                                         1   938.61µs   938.61µs   938.61µs   938.61µs
defn_resolve-user-settings                                     2     4.17µs     8.34µs     2.59µs     5.76µs
defn_get-entity-by-id                                          7   548.10µs     3.84ms   396.73µs   922.28µs
handler                                                        1    10.33ms    10.33ms    10.33ms    10.33ms
Clock total: 10.35ms
get-app-crud-form-habit-log-new

Span                                                       Calls       Mean      Total        Min        Max
defn_all-entities-for-user                                     2    16.11ms    32.21ms    11.60ms    20.61ms
defn_fetch-entities-by-ids                                     4     3.97ms    15.87ms      643ns    10.12ms
habit                                                          2     8.08ms    16.17ms     5.76ms    10.40ms
defn_resolve-user-settings_1                                   2     5.89µs    11.78µs     5.27µs     6.51µs
defn_resolve-user-settings_2                                   4     1.00µs     4.01µs      715ns     1.28µs
defn_pinned-goals-for-user                                     2   623.48µs     1.25ms   544.93µs   702.03µs
defn_get-user-authz                                            2   530.44µs     1.06ms   434.34µs   626.54µs
defn_all-for-user-query                                        2    16.14ms    32.27ms    11.63ms    20.64ms
defn_get-user-settings                                         2   929.97µs     1.86ms   913.25µs   946.70µs
defn_resolve-user-settings                                     6     4.81µs    28.88µs     2.79µs     7.61µs
defn_get-entity-by-id                                         12   824.19µs     9.89ms   427.09µs     2.36ms
handler                                                        2    30.71ms    61.42ms    25.29ms    36.13ms
Clock total: 61.46ms
get-app-crud-form-medication-log-new

Span                                                       Calls       Mean      Total        Min        Max
defn_all-entities-for-user                                     2   227.52ms   455.04ms     8.34ms   446.70ms
defn_fetch-entities-by-ids                                     4    11.48ms    45.92ms      581ns    43.36ms
defn_resolve-user-settings_1                                   2    30.94µs    61.88µs     5.70µs    56.18µs
defn_resolve-user-settings_2                                   4     1.19µs     4.76µs      845ns     1.44µs
defn_pinned-goals-for-user                                     2   659.36µs     1.32ms   600.68µs   718.04µs
defn_get-user-authz                                            2   814.05µs     1.63ms   807.64µs   820.47µs
defn_all-for-user-query                                        2   227.58ms   455.16ms     8.42ms   446.74ms
defn_get-user-settings                                         2     1.36ms     2.73ms     1.05ms     1.68ms
defn_resolve-user-settings                                     6    13.79µs    82.77µs     3.10µs    57.60µs
defn_get-entity-by-id                                         10   820.50µs     8.21ms   435.66µs     1.66ms
handler                                                        2   245.03ms   490.06ms    19.35ms   470.71ms
medication                                                     2   203.68ms   407.36ms     5.68ms   401.67ms
Clock total: 490.20ms
get-app-crud-form-project-log-edit-uuid

Span                                                       Calls       Mean      Total        Min        Max
defn_all-entities-for-user                                     2    11.01ms    22.02ms     5.85ms    16.18ms
defn_fetch-entities-by-ids                                     3     4.62ms    13.86ms      483ns    11.34ms
defn_resolve-user-settings_1                                   1     8.54µs     8.54µs     8.54µs     8.54µs
defn_get-entity-for-user                                       1     2.36ms     2.36ms     2.36ms     2.36ms
project                                                        1     4.73ms     4.73ms     4.73ms     4.73ms
defn_resolve-user-settings_2                                   3     1.45µs     4.35µs      998ns     1.83µs
defn_pinned-goals-for-user                                     1   416.78µs   416.78µs   416.78µs   416.78µs
defn_get-user-authz                                            1   626.98µs   626.98µs   626.98µs   626.98µs
defn_all-for-user-query                                        2    11.08ms    22.16ms     5.88ms    16.28ms
location                                                       1     3.24ms     3.24ms     3.24ms     3.24ms
defn_get-user-settings                                         1     1.10ms     1.10ms     1.10ms     1.10ms
defn_resolve-user-settings                                     4     6.00µs    24.02µs     4.35µs     9.55µs
defn_get-entity-by-id                                          8   889.61µs     7.12ms   560.57µs     2.13ms
handler                                                        1   101.27ms   101.27ms   101.27ms   101.27ms
Clock total: 101.32ms
get-app-exercise-session

Span                                                       Calls       Mean      Total        Min        Max
defn_active-timers-for-user                                   18    51.49ms   926.91ms     3.28ms   447.52ms
defn_recent-lines-for-user                                     5   167.86ms   839.32ms    36.36ms   489.57ms
defn_sets-for-sessions                                         4     4.19ms    16.78ms     2.16ms     7.31ms
defn_fetch-entities-by-ids                                    40    11.72ms   468.67ms      551ns   437.92ms
defn_sets-for-session                                         10     4.78ms    47.85ms   267.73µs    21.96ms
defn_distinct-field-values                                     8     1.23ms     9.87ms   711.98µs     2.42ms
defn_resolve-user-settings_1                                  36    10.37µs   373.30µs     4.25µs    36.52µs
defn_recent-sessions-for-user                                  4   253.27ms      1.01s    47.98ms   473.09ms
defn_lines-for-sets                                           14     3.52ms    49.34ms     2.38µs    18.19ms
defn_resolve-user-settings_2                                  36 848.5555555555555ns    30.55µs      485ns     4.20µs
defn_pinned-goals-for-user                                    18   723.81µs    13.03ms   502.65µs     1.02ms
defn_get-user-authz                                           18     3.95ms    71.06ms   480.45µs    54.38ms
defn_windowed-scan                                             5    38.46ms   192.30ms    19.31ms    89.62ms
defn_get-user-settings                                        18     1.32ms    23.77ms   779.86µs     2.42ms
defn_resolve-user-settings                                    72     8.16µs   587.16µs     1.62µs    59.21µs
defn_get-entity-by-id                                         56     1.91ms   106.77ms   379.22µs    54.36ms
handler                                                       18   208.84ms      3.76s    13.09ms   571.24ms
defn_exercise-labels-for-user                                  6    20.07ms   120.42ms     8.82ms    38.05ms
Clock total: 3.76s
get-app-exercise-session-uuid-summary

Span                                                       Calls       Mean      Total        Min        Max
defn_fetch-entities-by-ids                                     1     1.07µs     1.07µs     1.07µs     1.07µs
defn_sets-for-session                                          1   289.63µs   289.63µs   289.63µs   289.63µs
defn_resolve-user-settings_1                                   1     6.77µs     6.77µs     6.77µs     6.77µs
defn_get-entity-for-user                                       1   909.40µs   909.40µs   909.40µs   909.40µs
defn_lines-for-sets                                            1     2.89µs     2.89µs     2.89µs     2.89µs
defn_resolve-user-settings_2                                   1    770.0ns    770.0ns      770ns      770ns
defn_pinned-goals-for-user                                     1   503.75µs   503.75µs   503.75µs   503.75µs
defn_get-user-authz                                            1   623.99µs   623.99µs   623.99µs   623.99µs
defn_get-user-settings                                         1     1.33ms     1.33ms     1.33ms     1.33ms
defn_resolve-user-settings                                     2     5.64µs    11.28µs     3.69µs     7.59µs
defn_get-entity-by-id                                          3   825.84µs     2.48ms   543.54µs     1.32ms
handler                                                        1    18.40ms    18.40ms    18.40ms    18.40ms
defn_exercise-labels-for-user                                  1     8.07ms     8.07ms     8.07ms     8.07ms
Clock total: 18.41ms
get-app-log

Span                                                       Calls       Mean      Total        Min        Max
defn_fetch-entities-by-ids                                     1    930.0ns    930.0ns      930ns      930ns
defn_resolve-user-settings_1                                   2     4.15µs     8.31µs     2.77µs     5.54µs
defn_resolve-user-settings_2                                   2    457.0ns    914.0ns      281ns      633ns
defn_pinned-goals-for-user                                     1   605.30µs   605.30µs   605.30µs   605.30µs
defn_get-user-authz                                            1   601.97µs   601.97µs   601.97µs   601.97µs
defn_get-user-settings                                         1   993.75µs   993.75µs   993.75µs   993.75µs
defn_resolve-user-settings                                     4     3.27µs    13.09µs     1.64µs     6.31µs
defn_get-entity-by-id                                          2   784.58µs     1.57ms   591.49µs   977.67µs
handler                                                        1     9.42ms     9.42ms     9.42ms     9.42ms
Clock total: 9.44ms
get-app-monitoring-performance

Span                                                       Calls       Mean      Total        Min        Max
defn_entity-history-desc                                       4     1.14ms     4.55ms   293.69µs     2.63ms
defn_fetch-entities-by-ids                                     2    961.0ns     1.92µs      950ns      972ns
defn_resolve-user-settings_1                                   2    55.59µs   111.18µs    18.55µs    92.63µs
defn_resolve-user-settings_2                                   2    760.5ns     1.52µs      758ns      763ns
defn_pinned-goals-for-user                                     2     1.24ms     2.49ms   682.78µs     1.81ms
defn_get-user-authz                                            4     4.49ms    17.96ms   348.42µs    13.57ms
defn_get-user-settings                                         2     4.68ms     9.37ms   786.59µs     8.58ms
defn_resolve-user-settings                                     4    54.30µs   217.20µs    15.29µs    94.16µs
defn_get-entity-by-id                                          6     4.53ms    27.19ms   341.74µs    13.52ms
handler                                                        2   623.09ms      1.25s   552.10ms   694.08ms
Clock total: 1.25s
get-app-timers

Span                                                       Calls       Mean      Total        Min        Max
defn_active-timers-for-user                                   18    27.84ms   501.09ms     1.73ms   380.15ms
book                                                           3    21.39ms    64.16ms     3.48ms    43.81ms
defn_all-entities-for-user                                    16    14.67ms   234.71ms     3.22ms    51.16ms
meditation                                                     3     2.18ms     6.55ms     1.79ms     2.88ms
project                                                        4   324.72µs     1.30ms    73.19µs   965.96µs
defn_fetch-entities-by-ids                                    49     4.31ms   211.32ms      443ns    52.18ms
book                                                           3   203.59µs   610.78µs   159.58µs   290.94µs
defn_resolve-user-settings_1                                  33     6.71µs   221.54µs     2.70µs    46.17µs
meditation                                                     3   125.37µs   376.11µs    77.17µs   177.62µs
project                                                        4     5.27ms    21.07ms     3.13ms    10.56ms
defn_resolve-user-settings_2                                  49 717.5918367346939ns    35.16µs      228ns     1.29µs
defn_pinned-goals-for-user                                     6   851.26µs     5.11ms   383.23µs     1.28ms
defn_get-user-authz                                            6     1.50ms     9.01ms   675.33µs     2.41ms
defn_all-for-user-query                                       16    14.73ms   235.68ms     3.25ms    51.18ms
location                                                       6     3.94ms    23.64ms     2.29ms     5.20ms
defn_get-user-settings                                         6     1.36ms     8.16ms   974.01µs     1.81ms
defn_recent-completed-timer-logs                               9   163.16ms      1.47s    20.15ms   649.45ms
defn_resolve-user-settings                                    82     4.77µs   391.38µs     1.07µs    47.24µs
defn_get-entity-by-id                                         18    26.36ms   474.40ms   603.77µs   427.74ms
handler                                                        6   466.72ms      2.80s    46.16ms   875.82ms
Clock total: 2.80s
get-fonts-space-mono-space-mono-400-italic-latin-woff2

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1     1.56ms     1.56ms     1.56ms     1.56ms
Clock total: 1.60ms
get-sw-js

Span                                                       Calls       Mean      Total        Min        Max
handler                                                       26     5.91ms   153.59ms   504.62µs    87.46ms
Clock total: 155.46ms
other

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1      3.69s      3.69s      3.69s      3.69s
defn_put-performance-report!                                   1      3.12s      3.12s      3.12s      3.12s
defn_get-user-authz                                            1   852.63µs   852.63µs   852.63µs   852.63µs
defn_get-entity-by-id                                          2     7.09ms    14.18ms   844.15µs    13.34ms
defn_get-user-settings                                         1    13.39ms    13.39ms    13.39ms    13.39ms
Clock total: 3.69s
post-app-crud-exercise-session-uuid-delete

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   306.83ms   306.83ms   306.83ms   306.83ms
defn_soft-delete-entity!                                       1   299.36ms   299.36ms   299.36ms   299.36ms
defn_get-entity-for-user                                       1     2.15ms     2.15ms     2.15ms     2.15ms
defn_get-user-settings                                         1     2.43ms     2.43ms     2.43ms     2.43ms
defn_get-entity-by-id                                          1     2.42ms     2.42ms     2.42ms     2.42ms
Clock total: 306.85ms
post-app-crud-habit-log

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   363.27ms   363.27ms   363.27ms   363.27ms
defn_create-entity!                                            1   355.06ms   355.06ms   355.06ms   355.06ms
defn_entity-doc                                                1    14.07µs    14.07µs    14.07µs    14.07µs
defn_get-entity-by-id                                          4   835.57µs     3.34ms   470.74µs     1.76ms
defn_get-user-settings                                         1     1.78ms     1.78ms     1.78ms     1.78ms
Clock total: 363.28ms
post-app-crud-medication-log

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   368.90ms   368.90ms   368.90ms   368.90ms
defn_create-entity!                                            1   359.34ms   359.34ms   359.34ms   359.34ms
defn_entity-doc                                                1   118.01µs   118.01µs   118.01µs   118.01µs
defn_get-entity-by-id                                          4   698.68µs     2.79ms   441.64µs     1.04ms
defn_get-user-settings                                         1     1.06ms     1.06ms     1.06ms     1.06ms
Clock total: 368.92ms
post-app-crud-project-log-uuid

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   362.84ms   362.84ms   362.84ms   362.84ms
defn_update-entity!                                            1   353.66ms   353.66ms   353.66ms   353.66ms
defn_get-entity-by-id                                          4   704.98µs     2.82ms   543.26µs     1.08ms
defn_get-entity-for-user                                       1   706.14µs   706.14µs   706.14µs   706.14µs
defn_get-user-settings                                         1     1.09ms     1.09ms     1.09ms     1.09ms
Clock total: 362.85ms
post-app-exercise-session-start

Span                                                       Calls       Mean      Total        Min        Max
defn_active-timers-for-user                                    2     3.74ms     7.47ms     3.37ms     4.10ms
defn_fetch-entities-by-ids                                     2     1.14µs     2.27µs      888ns     1.38µs
defn_resolve-user-settings_1                                   2     4.83µs     9.66µs     4.51µs     5.14µs
defn_create-entity!                                            2   234.58ms   469.16ms   231.92ms   237.24ms
defn_entity-doc                                                2    21.85µs    43.70µs    17.72µs    25.97µs
defn_resolve-user-settings_2                                   2    648.5ns     1.30µs      597ns      700ns
defn_get-user-settings                                         2   885.67µs     1.77ms   811.97µs   959.37µs
defn_resolve-user-settings                                     4     3.92µs    15.70µs     1.82µs     6.47µs
defn_get-entity-by-id                                          2   866.12µs     1.73ms   798.63µs   933.61µs
handler                                                        2   242.42ms   484.84ms   239.00ms   245.84ms
Clock total: 484.87ms
post-app-exercise-session-uuid-end

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        2   325.55ms   651.10ms   311.91ms   339.19ms
defn_update-entity!                                            2   320.20ms   640.40ms   307.11ms   333.29ms
defn_sets-for-session                                          2   502.12µs     1.00ms   373.60µs   630.65µs
defn_get-entity-for-user                                       2     1.35ms     2.70ms   785.35µs     1.91ms
defn_get-user-settings                                         2     1.11ms     2.21ms   946.36µs     1.27ms
defn_get-entity-by-id                                          2     1.09ms     2.18ms   932.36µs     1.25ms
Clock total: 651.12ms
post-app-exercise-session-uuid-set-start

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   304.50ms   304.50ms   304.50ms   304.50ms
defn_create-entity!                                            1   291.61ms   291.61ms   291.61ms   291.61ms
defn_entity-doc                                                1    16.19µs    16.19µs    16.19µs    16.19µs
defn_sets-for-session                                          1   800.26µs   800.26µs   800.26µs   800.26µs
defn_get-entity-for-user                                       1     4.03ms     4.03ms     4.03ms     4.03ms
defn_get-user-settings                                         1     1.49ms     1.49ms     1.49ms     1.49ms
defn_get-entity-by-id                                          1     1.46ms     1.46ms     1.46ms     1.46ms
Clock total: 304.51ms
post-app-exercise-set-uuid-line

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   260.44ms   260.44ms   260.44ms   260.44ms
defn_create-entity!                                            1   253.88ms   253.88ms   253.88ms   253.88ms
defn_entity-doc                                                1    18.39µs    18.39µs    18.39µs    18.39µs
defn_get-entity-for-user                                       1     1.38ms     1.38ms     1.38ms     1.38ms
defn_get-user-settings                                         1     1.12ms     1.12ms     1.12ms     1.12ms
defn_get-entity-by-id                                          1     1.11ms     1.11ms     1.11ms     1.11ms
Clock total: 260.45ms
post-app-exercise-set-uuid-stop

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   296.55ms   296.55ms   296.55ms   296.55ms
defn_update-entity!                                            1   285.11ms   285.11ms   285.11ms   285.11ms
defn_get-entity-for-user                                       1     1.65ms     1.65ms     1.65ms     1.65ms
defn_get-user-settings                                         1   929.68µs   929.68µs   929.68µs   929.68µs
defn_get-entity-by-id                                          1   915.75µs   915.75µs   915.75µs   915.75µs
Clock total: 296.57ms
post-app-timers-start-project-log

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   300.89ms   300.89ms   300.89ms   300.89ms
defn_create-entity!                                            1   279.86ms   279.86ms   279.86ms   279.86ms
defn_entity-doc                                                1    15.30µs    15.30µs    15.30µs    15.30µs
defn_get-entity-by-id                                          2   788.57µs     1.58ms   589.75µs   987.38µs
defn_running-timers-for-parent                                 1    14.62ms    14.62ms    14.62ms    14.62ms
defn_fetch-entities-by-ids                                     1    903.0ns    903.0ns      903ns      903ns
defn_get-user-settings                                         1     1.00ms     1.00ms     1.00ms     1.00ms
Clock total: 300.90ms
```

</details>

## Raw snapshot (2026-11-04)

<details>
<summary>Performance dashboard, live metrics at 2026-11-04T23:32:35Z (instance e440525d…, SHA f50d0fc6) — active workout with lines, Home, Timers, Today; last snapshot before the 2026-11-02 change deploys</summary>

```
Performance Dashboard (This Instance)
INSTANCE
e440525d-3456-4120-ab9c-37eba9ecbd6d
GIT SHA
f50d0fc628a08f07340384dd5c4ac68211ebc1e2
TOTAL SNAPSHOTS
2
LATEST SNAPSHOT
2026-11-04T23:28:35.792386932Z
Persist & Reset Metrics
Live Metrics (since last persist)
Snapshot taken at 2026-11-04T23:32:35.318312130Z.

get-app

Span                                                       Calls       Mean      Total        Min        Max
calendar-event                                                 1     5.12ms     5.12ms     5.12ms     5.12ms
defn_active-timers-for-user                                    5   182.85ms   914.24ms     6.84ms   681.87ms
meditation-log                                                 1     6.70ms     6.70ms     6.70ms     6.70ms
reading-log                                                    1    81.29ms    81.29ms    81.29ms    81.29ms
calendar-event                                                 1    13.04ms    13.04ms    13.04ms    13.04ms
defn_direct-sensitivity-clauses                                1     1.23ms     1.23ms     1.23ms     1.23ms
defn_recent-activity-across-types                              1      2.38s      2.38s      2.38s      2.38s
defn_all-entities-for-user                                     1    18.15ms    18.15ms    18.15ms    18.15ms
defn_fetch-entities-by-ids                                    13     8.96ms   116.42ms      351ns    74.38ms
recent-activity-pull                                           1    35.12ms    35.12ms    35.12ms    35.12ms
defn_resolve-user-settings_1                                  13    12.80µs   166.44µs      769ns    68.09µs
symptom-episode                                                1     3.56ms     3.56ms     3.56ms     3.56ms
boulder-session                                                1     1.18ms     1.18ms     1.18ms     1.18ms
symptom-log                                                    1     4.46ms     4.46ms     4.46ms     4.46ms
mood-log                                                       1     1.17ms     1.17ms     1.17ms     1.17ms
defn_dashboard-upcoming-events                                 1    18.60ms    18.60ms    18.60ms    18.60ms
defn_resolve-user-settings_2                                  13 536.1538461538462ns     6.97µs       86ns     1.24µs
defn_pinned-goals-for-user                                     5   952.99µs     4.76ms   429.41µs     1.33ms
defn_bounded-pmap                                              1      1.69s      1.69s      1.69s      1.69s
defn_get-user-authz                                            3   653.48µs     1.96ms   561.69µs   709.35µs
defn_windowed-scan                                            13   266.40ms      3.46s     1.16ms      1.68s
project-log                                                    1   215.94ms   215.94ms   215.94ms   215.94ms
habit-log                                                      1   673.59ms   673.59ms   673.59ms   673.59ms
exercise-session                                               1   100.43ms   100.43ms   100.43ms   100.43ms
defn_get-user-settings                                         3     4.95ms    14.86ms   695.18µs     7.25ms
task                                                           1      1.68s      1.68s      1.68s      1.68s
bm-log                                                         1   663.78ms   663.78ms   663.78ms   663.78ms
defn_resolve-user-settings                                    26     7.63µs   198.26µs      482ns    68.37µs
defn_get-entity-by-id                                        139     1.87ms   259.37ms   265.06µs    55.24ms
handler                                                        3      1.37s      4.10s    21.45ms      4.04s
defn_count-tasks-by-state                                      1    64.28ms    64.28ms    64.28ms    64.28ms
calendar-event                                                 1   151.47µs   151.47µs   151.47µs   151.47µs
medication-log                                                 1    24.36ms    24.36ms    24.36ms    24.36ms
Clock total: 4.10s
get-app-exercise-session

Span                                                       Calls       Mean      Total        Min        Max
defn_active-timers-for-user                                   10    11.62ms   116.21ms     4.88ms    47.13ms
defn_recent-lines-for-user                                     5      1.48s      7.40s      1.44s      1.59s
defn_all-entities-for-user                                    20   624.30ms     12.49s    58.37ms   786.28ms
defn_fetch-entities-by-ids                                    45   271.77ms     12.23s      183ns   704.34ms
defn_sets-for-session                                         10     2.60ms    26.02ms     1.82ms     3.73ms
defn_resolve-user-settings_1                                  20    14.51µs   290.18µs     1.79µs   101.19µs
exercise                                                      20    78.61ms      1.57s    29.49ms   658.89ms
defn_lines-for-sets                                           10      2.89s     28.87s      2.69s      3.05s
defn_resolve-user-settings_2                                  40    958.9ns    38.36µs      332ns     1.81µs
defn_pinned-goals-for-user                                    10     3.02ms    30.17ms   591.15µs    17.03ms
defn_get-user-authz                                           10    67.08ms   670.77ms     1.29ms   631.11ms
defn_windowed-scan                                             5      1.21s      6.07s   826.69ms      1.57s
defn_all-for-user-query                                       20   624.50ms     12.49s    58.59ms   786.38ms
defn_get-user-settings                                        10     1.69ms    16.95ms   770.59µs     6.88ms
defn_resolve-user-settings                                    60     6.44µs   386.38µs      806ns   101.50µs
defn_get-entity-by-id                                         30    24.14ms   724.21ms   766.04µs   630.93ms
handler                                                       10      5.06s     50.64s      4.18s      6.09s
Clock total: 50.58s
get-app-monitoring-performance

Span                                                       Calls       Mean      Total        Min        Max
defn_entity-history-desc                                       2     2.34ms     4.68ms     1.62ms     3.06ms
defn_fetch-entities-by-ids                                     1     1.11µs     1.11µs     1.11µs     1.11µs
defn_resolve-user-settings_1                                   1    13.95µs    13.95µs    13.95µs    13.95µs
defn_resolve-user-settings_2                                   1    524.0ns    524.0ns      524ns      524ns
defn_pinned-goals-for-user                                     1     3.68ms     3.68ms     3.68ms     3.68ms
defn_get-user-authz                                            2   744.33µs     1.49ms   557.89µs   930.78µs
defn_get-user-settings                                         1     3.58ms     3.58ms     3.58ms     3.58ms
defn_resolve-user-settings                                     2     8.54µs    17.08µs     2.92µs    14.15µs
defn_get-entity-by-id                                          3     1.67ms     5.01ms   532.35µs     3.56ms
handler                                                        1   706.10ms   706.10ms   706.10ms   706.10ms
Clock total: 706.21ms
get-app-task-today

Span                                                       Calls       Mean      Total        Min        Max
defn_direct-sensitivity-clauses                                5   666.47µs     3.33ms    33.07µs     2.08ms
defn_all-entities-for-user                                     1     8.60ms     8.60ms     8.60ms     8.60ms
defn_projects-for-user                                         1     9.07ms     9.07ms     9.07ms     9.07ms
defn_fetch-entities-by-ids                                     3     1.19ms     3.57ms      393ns     3.57ms
defn_tasks-completed-today                                     1    27.21ms    27.21ms    27.21ms    27.21ms
defn_tasks-for-today                                           1   259.99ms   259.99ms   259.99ms   259.99ms
defn_count-tasks-completed-all-time                            1   802.01ms   802.01ms   802.01ms   802.01ms
defn_resolve-user-settings_1                                   3     7.84µs    23.52µs     2.44µs    16.62µs
project                                                        1     4.90ms     4.90ms     4.90ms     4.90ms
defn_resolve-user-settings_2                                   3 629.6666666666666ns     1.89µs      517ns      711ns
defn_pinned-goals-for-user                                     2   700.85µs     1.40ms   676.02µs   725.68µs
defn_get-user-authz                                            2     1.38ms     2.75ms     1.27ms     1.48ms
defn_count-tasks-completed-in-range                            2   138.60ms   277.20ms    38.69ms   238.50ms
defn_get-user-settings                                         2     2.10ms     4.20ms     1.10ms     3.10ms
defn_resolve-user-settings                                     6     5.11µs    30.66µs     1.32µs    16.85µs
defn_get-entity-by-id                                          7     1.40ms     9.79ms   572.81µs     3.10ms
handler                                                        2   732.62ms      1.47s    58.24ms      1.41s
Clock total: 1.47s
get-app-timers

Span                                                       Calls       Mean      Total        Min        Max
defn_active-timers-for-user                                    6     7.03ms    42.15ms     1.44ms    16.92ms
book                                                           1     5.78ms     5.78ms     5.78ms     5.78ms
defn_all-entities-for-user                                     5     9.74ms    48.68ms     4.51ms    17.51ms
meditation                                                     1     3.01ms     3.01ms     3.01ms     3.01ms
project                                                        1   178.52µs   178.52µs   178.52µs   178.52µs
defn_fetch-entities-by-ids                                    16     2.97ms    47.46ms      182ns    14.61ms
book                                                           1   381.38µs   381.38µs   381.38µs   381.38µs
defn_resolve-user-settings_1                                  11     3.01µs    33.09µs     1.01µs    13.01µs
meditation                                                     1   122.93µs   122.93µs   122.93µs   122.93µs
project                                                        1     8.60ms     8.60ms     8.60ms     8.60ms
defn_resolve-user-settings_2                                  16  587.625ns     9.40µs      344ns     1.39µs
defn_pinned-goals-for-user                                     2    12.65ms    25.30ms     1.31ms    23.99ms
defn_get-user-authz                                            2    11.14ms    22.28ms   484.80µs    21.79ms
defn_all-for-user-query                                        5     9.79ms    48.94ms     4.59ms    17.52ms
location                                                       2     4.05ms     8.09ms     2.77ms     5.32ms
defn_get-user-settings                                         2   908.85µs     1.82ms   888.25µs   929.45µs
defn_recent-completed-timer-logs                               3   449.44ms      1.35s    25.33ms   696.13ms
defn_resolve-user-settings                                    27     2.03µs    54.73µs      537ns    13.35µs
defn_get-entity-by-id                                          6     4.76ms    28.54ms   473.91µs    21.78ms
handler                                                        2   777.45ms      1.55s    45.21ms      1.51s
Clock total: 1.55s
get-apple-touch-icon-png

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1     1.17ms     1.17ms     1.17ms     1.17ms
Clock total: 1.18ms
get-apple-touch-icon-precomposed-png

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1    82.29ms    82.29ms    82.29ms    82.29ms
Clock total: 83.78ms
get-favicon-ico

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   987.37µs   987.37µs   987.37µs   987.37µs
Clock total: 995.81µs
get-img-glider-png

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1     1.79ms     1.79ms     1.79ms     1.79ms
Clock total: 1.80ms
get-img-icon-192-png

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   375.01µs   375.01µs   375.01µs   375.01µs
Clock total: 380.14µs
get-sw-js

Span                                                       Calls       Mean      Total        Min        Max
handler                                                       11    61.95ms   681.42ms     2.63ms   611.54ms
Clock total: 689.72ms
other

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1      9.84s      9.84s      9.84s      9.84s
defn_put-performance-report!                                   1      6.67s      6.67s      6.67s      6.67s
defn_get-user-authz                                            1   663.69µs   663.69µs   663.69µs   663.69µs
defn_get-entity-by-id                                          2     3.92ms     7.84ms   548.66µs     7.29ms
defn_get-user-settings                                         1     7.36ms     7.36ms     7.36ms     7.36ms
Clock total: 9.84s
post-app-exercise-session-uuid-set-start

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   244.56ms   244.56ms   244.56ms   244.56ms
defn_create-entity!                                            1   232.44ms   232.44ms   232.44ms   232.44ms
defn_entity-doc                                                1    47.73µs    47.73µs    47.73µs    47.73µs
defn_sets-for-session                                          1     1.88ms     1.88ms     1.88ms     1.88ms
defn_get-entity-for-user                                       1     1.97ms     1.97ms     1.97ms     1.97ms
defn_get-user-settings                                         1     1.15ms     1.15ms     1.15ms     1.15ms
defn_get-entity-by-id                                          1     1.14ms     1.14ms     1.14ms     1.14ms
Clock total: 244.57ms
post-app-exercise-set-uuid-line

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   264.87ms   264.87ms   264.87ms   264.87ms
defn_create-entity!                                            1   252.66ms   252.66ms   252.66ms   252.66ms
defn_entity-doc                                                1    53.44µs    53.44µs    53.44µs    53.44µs
defn_get-entity-for-user                                       1     5.08ms     5.08ms     5.08ms     5.08ms
defn_get-user-settings                                         1   911.66µs   911.66µs   911.66µs   911.66µs
defn_get-entity-by-id                                          1   892.48µs   892.48µs   892.48µs   892.48µs
Clock total: 264.88ms
post-app-exercise-set-uuid-restart

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1      1.67s      1.67s      1.67s      1.67s
defn_update-entity!                                            1      1.64s      1.64s      1.64s      1.64s
defn_get-entity-for-user                                       1     4.16ms     4.16ms     4.16ms     4.16ms
defn_get-user-settings                                         1    10.15ms    10.15ms    10.15ms    10.15ms
defn_get-entity-by-id                                          1    10.11ms    10.11ms    10.11ms    10.11ms
Clock total: 1.67s
post-app-exercise-set-uuid-stop

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   392.55ms   392.55ms   392.55ms   392.55ms
defn_update-entity!                                            1   383.51ms   383.51ms   383.51ms   383.51ms
defn_get-entity-for-user                                       1     1.15ms     1.15ms     1.15ms     1.15ms
defn_get-user-settings                                         1   977.16µs   977.16µs   977.16µs   977.16µs
defn_get-entity-by-id                                          1   973.11µs   973.11µs   973.11µs   973.11µs
Clock total: 392.56ms
```

</details>

## Raw snapshot (2026-11-02)

<details>
<summary>Performance dashboard, live metrics at 2026-11-02T14:57:12Z (instance e440525d…, SHA f50d0fc6) — workout screen before the 2026-11-02 change</summary>

```
Performance Dashboard (This Instance)
INSTANCE
e440525d-3456-4120-ab9c-37eba9ecbd6d
GIT SHA
f50d0fc628a08f07340384dd5c4ac68211ebc1e2
TOTAL SNAPSHOTS
1
LATEST SNAPSHOT
2026-11-02T14:56:47.570429530Z
Persist & Reset Metrics
Live Metrics (since last persist)
Snapshot taken at 2026-11-02T14:57:12.865045061Z.

get-app-exercise-session

Span                                                       Calls       Mean      Total        Min        Max
defn_active-timers-for-user                                    3   211.83ms   635.49ms    11.20ms   593.03ms
defn_recent-lines-for-user                                     1      1.17s      1.17s      1.17s      1.17s
defn_sets-for-sessions                                         1      2.19s      2.19s      2.19s      2.19s
defn_all-entities-for-user                                     2   740.77ms      1.48s   684.63ms   796.92ms
defn_fetch-entities-by-ids                                    10   144.29ms      1.44s      219ns   712.08ms
defn_sets-for-session                                          1     1.61ms     1.61ms     1.61ms     1.61ms
defn_distinct-field-values                                     2     3.82ms     7.63ms     3.16ms     4.47ms
defn_resolve-user-settings_1                                   6    31.23µs   187.36µs     2.77µs   107.79µs
exercise                                                       2    58.93ms   117.86ms    33.49ms    84.37ms
defn_recent-sessions-for-user                                  1   691.87ms   691.87ms   691.87ms   691.87ms
defn_lines-for-sets                                            2      1.07s      2.13s     1.22µs      2.13s
defn_resolve-user-settings_2                                   8  768.375ns     6.15µs      374ns     1.60µs
defn_pinned-goals-for-user                                     3     1.16ms     3.47ms   898.75µs     1.55ms
defn_get-user-authz                                            3     4.27ms    12.81ms   635.94µs     8.37ms
defn_windowed-scan                                             1      1.12s      1.12s      1.12s      1.12s
defn_all-for-user-query                                        2   742.00ms      1.48s   686.79ms   797.21ms
defn_get-user-settings                                         3     1.08ms     3.23ms   783.26µs     1.23ms
defn_resolve-user-settings                                    14    18.61µs   260.48µs      988ns   108.27µs
defn_get-entity-by-id                                         12     1.75ms    20.99ms   410.50µs     8.33ms
handler                                                        3      2.81s      8.43s    47.18ms      5.67s
Clock total: 8.43s
get-app-monitoring-performance

Span                                                       Calls       Mean      Total        Min        Max
defn_entity-history-desc                                       2     2.07ms     4.13ms     1.74ms     2.40ms
defn_fetch-entities-by-ids                                     1     9.90µs     9.90µs     9.90µs     9.90µs
defn_resolve-user-settings_1                                   1    81.43µs    81.43µs    81.43µs    81.43µs
defn_resolve-user-settings_2                                   1    549.0ns    549.0ns      549ns      549ns
defn_pinned-goals-for-user                                     1     1.40ms     1.40ms     1.40ms     1.40ms
defn_get-user-authz                                            2     4.46ms     8.91ms   734.54µs     8.18ms
defn_get-user-settings                                         1    10.70ms    10.70ms    10.70ms    10.70ms
defn_resolve-user-settings                                     2    67.27µs   134.55µs    52.75µs    81.79µs
defn_get-entity-by-id                                          3     6.49ms    19.48ms   652.36µs    10.68ms
handler                                                        1   908.88ms   908.88ms   908.88ms   908.88ms
Clock total: 908.94ms
get-sw-js

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        4    20.14ms    80.56ms     1.86ms    61.07ms
Clock total: 81.36ms
other

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1      7.73s      7.73s      7.73s      7.73s
defn_put-performance-report!                                   1      5.78s      5.78s      5.78s      5.78s
defn_get-user-authz                                            1   795.53µs   795.53µs   795.53µs   795.53µs
defn_get-entity-by-id                                          2     4.33ms     8.66ms   773.29µs     7.88ms
defn_get-user-settings                                         1     7.92ms     7.92ms     7.92ms     7.92ms
Clock total: 7.73s
post-app-exercise-session-start

Span                                                       Calls       Mean      Total        Min        Max
defn_active-timers-for-user                                    1     5.63ms     5.63ms     5.63ms     5.63ms
defn_fetch-entities-by-ids                                     1    501.0ns    501.0ns      501ns      501ns
defn_resolve-user-settings_1                                   1     3.19µs     3.19µs     3.19µs     3.19µs
defn_create-entity!                                            1   266.71ms   266.71ms   266.71ms   266.71ms
defn_entity-doc                                                1   222.38µs   222.38µs   222.38µs   222.38µs
defn_resolve-user-settings_2                                   1    478.0ns    478.0ns      478ns      478ns
defn_get-user-settings                                         1     1.42ms     1.42ms     1.42ms     1.42ms
defn_resolve-user-settings                                     2     2.32µs     4.63µs      977ns     3.66µs
defn_get-entity-by-id                                          1     1.41ms     1.41ms     1.41ms     1.41ms
handler                                                        1   285.14ms   285.14ms   285.14ms   285.14ms
Clock total: 285.16ms
```

</details>

## Raw snapshot (2026-10-25)

<details>
<summary>Performance dashboard, live metrics at 2026-10-25T23:32:58Z (instance e7a73aed…, SHA 5236231c)</summary>

```
Performance Dashboard (This Instance)
INSTANCE
e7a73aed-13d5-4704-8c6d-f0527256351c
GIT SHA
5236231c6662f757b9c4cf4ef745e5f0bda4333d
TOTAL SNAPSHOTS
2
LATEST SNAPSHOT
2026-10-25T23:25:58.939743766Z
Persist & Reset Metrics
Live Metrics (since last persist)
Snapshot taken at 2026-10-25T23:32:58.938665011Z.

get-app

Span                                                       Calls       Mean      Total        Min        Max
calendar-event                                                 3    51.04ms   153.13ms     4.02ms    80.83ms
defn_active-timers-for-user                                   15    78.90ms      1.18s     1.52ms   625.53ms
meditation-log                                                 3   180.13ms   540.40ms     6.83ms   522.62ms
reading-log                                                    3    13.41ms    40.22ms    10.91ms    17.26ms
calendar-event                                                 3     4.26ms    12.79ms     3.87ms     4.67ms
defn_direct-sensitivity-clauses                                3    23.39µs    70.16µs    21.28µs    25.97µs
defn_recent-activity-across-types                              3      1.18s      3.54s      1.05s      1.25s
defn_all-entities-for-user                                     3    30.41ms    91.22ms     9.00ms    71.47ms
defn_fetch-entities-by-ids                                    39     7.57ms   295.38ms      495ns    90.98ms
recent-activity-pull                                           3    37.81ms   113.44ms    11.98ms    61.82ms
defn_resolve-user-settings_1                                  39     6.02µs   234.90µs     1.41µs    14.70µs
symptom-episode                                                3     4.43ms    13.29ms     1.29ms     6.35ms
boulder-session                                                3   963.12µs     2.89ms   868.48µs     1.07ms
symptom-log                                                    3    31.27ms    93.82ms     5.02ms    79.57ms
mood-log                                                       3     1.17ms     3.50ms   476.04µs     1.67ms
defn_dashboard-upcoming-events                                 3    30.66ms    91.97ms     9.24ms    71.71ms
defn_resolve-user-settings_2                                  39 463.05128205128204ns    18.06µs      127ns      878ns
defn_pinned-goals-for-user                                    15     3.36ms    50.43ms   446.68µs    38.11ms
defn_bounded-pmap                                              3      1.11s      3.32s   977.19ms      1.23s
defn_get-user-authz                                            9   831.70µs     7.49ms   500.58µs     1.45ms
defn_windowed-scan                                            39   187.59ms      7.32s   468.84µs      1.23s
project-log                                                    3   396.43ms      1.19s   196.17ms   689.01ms
habit-log                                                      3   225.50ms   676.50ms    47.85ms   539.29ms
exercise-session                                               3   265.57ms   796.71ms    98.16ms   588.41ms
defn_get-user-settings                                         9     1.53ms    13.79ms     1.13ms     1.97ms
task                                                           3      1.10s      3.31s   974.73ms      1.23s
bm-log                                                         3    66.90ms   200.69ms    32.87ms   102.14ms
defn_resolve-user-settings                                    78     5.30µs   413.64µs      679ns    15.80µs
defn_get-entity-by-id                                        414     3.86ms      1.60s   363.42µs   489.25ms
handler                                                        9   649.78ms      5.85s     7.81ms      2.15s
defn_count-tasks-by-state                                      3     7.69ms    23.07ms     6.40ms     8.43ms
calendar-event                                                 3   138.62µs   415.85µs   111.02µs   165.62µs
medication-log                                                 3    98.72ms   296.17ms    92.45ms   104.43ms
Clock total: 5.85s
get-app-exercise-session

Span                                                       Calls       Mean      Total        Min        Max
defn_active-timers-for-user                                   10     5.49ms    54.92ms     3.62ms    10.47ms
defn_sets-for-sessions                                         5      1.10s      5.51s   766.07ms      1.32s
defn_fetch-entities-by-ids                                    25     2.61ms    65.14ms      681ns    43.76ms
defn_distinct-field-values                                    10     1.17ms    11.71ms   833.08µs     1.43ms
defn_resolve-user-settings_1                                  20     5.42µs   108.31µs     2.91µs    10.02µs
defn_recent-sessions-for-user                                  5   278.68ms      1.39s    84.16ms   589.77ms
defn_lines-for-sets                                            5   855.64ms      4.28s   747.36ms      1.16s
defn_resolve-user-settings_2                                  20    534.5ns    10.69µs      322ns     1.14µs
defn_pinned-goals-for-user                                    10   870.18µs     8.70ms   428.28µs     2.34ms
defn_get-user-authz                                           10     2.98ms    29.82ms   589.75µs     5.57ms
defn_get-user-settings                                        10     1.98ms    19.83ms   894.46µs     6.44ms
defn_resolve-user-settings                                    40     4.77µs   190.68µs     1.18µs    11.48µs
defn_get-entity-by-id                                         45     1.53ms    68.97ms   326.91µs     6.85ms
handler                                                       10      1.25s     12.47s    12.98ms      2.66s
Clock total: 12.47s
get-app-goals

Span                                                       Calls       Mean      Total        Min        Max
defn_reading-logs-for-book                                     2    20.04ms    40.08ms    13.58ms    26.51ms
defn_goal-source-records                                       8      1.27s     10.13s    27.23ms      4.11s
defn_goals-for-user                                            4     6.44ms    25.78ms     2.27ms     9.93ms
defn_all-entities-for-user                                     4     6.42ms    25.67ms     2.26ms     9.91ms
defn_fetch-entities-by-ids                                    38    20.38ms   774.49ms      775ns   104.25ms
defn_resolve-user-settings_1                                   8     6.90µs    55.24µs     3.37µs    13.89µs
goal                                                           4     4.19ms    16.77ms     1.16ms     7.46ms
defn_resolve-user-settings_2                                   8  486.375ns     3.89µs      263ns      770ns
defn_pinned-goals-for-user                                     4    15.28ms    61.12ms   505.52µs    58.96ms
defn_get-user-authz                                            4     1.41ms     5.64ms   602.28µs     2.46ms
defn_get-user-settings                                         4     1.29ms     5.15ms   915.40µs     1.76ms
defn_resolve-user-settings                                    16     5.90µs    94.45µs     1.31µs    15.11µs
defn_get-entity-by-id                                          8     1.32ms    10.53ms   591.27µs     2.39ms
handler                                                        4      2.66s     10.62s    25.97ms      6.14s
Clock total: 10.62s
get-app-monitoring-performance

Span                                                       Calls       Mean      Total        Min        Max
defn_entity-history-desc                                       2   349.66µs   699.33µs   340.84µs   358.49µs
defn_fetch-entities-by-ids                                     1     1.08µs     1.08µs     1.08µs     1.08µs
defn_resolve-user-settings_1                                   1     7.73µs     7.73µs     7.73µs     7.73µs
defn_resolve-user-settings_2                                   1    348.0ns    348.0ns      348ns      348ns
defn_pinned-goals-for-user                                     1   889.98µs   889.98µs   889.98µs   889.98µs
defn_get-user-authz                                            2     1.06ms     2.13ms   912.76µs     1.21ms
defn_get-user-settings                                         1     6.03ms     6.03ms     6.03ms     6.03ms
defn_resolve-user-settings                                     2     7.01µs    14.02µs     5.02µs     9.00µs
defn_get-entity-by-id                                          3     2.70ms     8.09ms   904.48µs     5.98ms
handler                                                        1    99.83ms    99.83ms    99.83ms    99.83ms
Clock total: 99.86ms
get-app-task-today

Span                                                       Calls       Mean      Total        Min        Max
defn_direct-sensitivity-clauses                               15   106.56µs     1.60ms    20.75µs     1.14ms
defn_all-entities-for-user                                     3    20.35ms    61.04ms     7.90ms    45.04ms
defn_projects-for-user                                         3    20.42ms    61.26ms     7.98ms    45.13ms
defn_fetch-entities-by-ids                                     9     1.53ms    13.73ms      787ns     6.54ms
defn_tasks-completed-today                                     3   735.70µs     2.21ms   594.76µs   850.88µs
defn_tasks-for-today                                           3    37.86ms   113.58ms    32.84ms    41.41ms
defn_count-tasks-completed-all-time                            3    28.28ms    84.84ms    24.71ms    35.41ms
defn_resolve-user-settings_1                                   9     6.54µs    58.87µs     2.94µs    11.59µs
project                                                        3    15.64ms    46.91ms     4.02ms    38.33ms
defn_resolve-user-settings_2                                   9 573.6666666666666ns     5.16µs      279ns     1.15µs
defn_pinned-goals-for-user                                     6   761.64µs     4.57ms   509.89µs   885.58µs
defn_get-user-authz                                            6   766.60µs     4.60ms   628.17µs     1.09ms
defn_count-tasks-completed-in-range                            6    52.76ms   316.58ms    25.74ms    76.66ms
defn_get-user-settings                                         6     3.79ms    22.72ms   914.08µs    11.51ms
defn_resolve-user-settings                                    18     5.82µs   104.82µs     1.03µs    12.76µs
defn_get-entity-by-id                                         21     1.55ms    32.58ms   442.47µs    11.06ms
handler                                                        6   183.75ms      1.10s     7.24ms   676.69ms
Clock total: 1.10s
get-app-timers

Span                                                       Calls       Mean      Total        Min        Max
defn_active-timers-for-user                                   18     5.68ms   102.28ms     1.69ms    25.27ms
book                                                           3     3.69ms    11.06ms     3.18ms     4.57ms
defn_all-entities-for-user                                    15    46.36ms   695.41ms     2.41ms   560.30ms
meditation                                                     3     1.88ms     5.63ms     1.13ms     3.13ms
project                                                        3   111.58µs   334.75µs    84.14µs   135.60µs
defn_fetch-entities-by-ids                                    48    13.46ms   645.89ms      561ns   553.72ms
book                                                           3   197.04µs   591.13µs   156.76µs   274.28µs
defn_resolve-user-settings_1                                  33     4.62µs   152.42µs     2.44µs    17.04µs
meditation                                                     3   117.35µs   352.05µs   103.08µs   140.99µs
project                                                        3     3.13ms     9.39ms     2.87ms     3.51ms
defn_resolve-user-settings_2                                  48 523.5416666666666ns    25.13µs      216ns     1.12µs
defn_pinned-goals-for-user                                     6   712.85µs     4.28ms   480.41µs     1.17ms
defn_get-user-authz                                            6   745.65µs     4.47ms   524.15µs     1.22ms
defn_all-for-user-query                                       15    46.40ms   696.01ms     2.44ms   560.34ms
location                                                       6     9.70ms    58.20ms     1.95ms    41.58ms
defn_get-user-settings                                         6     1.41ms     8.43ms     1.11ms     1.95ms
defn_recent-completed-timer-logs                               9    96.73ms   870.53ms    17.47ms   543.08ms
defn_resolve-user-settings                                    81     3.50µs   283.47µs      838ns    17.91µs
defn_get-entity-by-id                                         18     1.23ms    22.11ms   457.50µs     5.60ms
handler                                                        6   372.07ms      2.23s    28.70ms   772.22ms
Clock total: 2.23s
get-css-main-css

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1     1.08ms     1.08ms     1.08ms     1.08ms
Clock total: 1.11ms
get-fonts-space-mono-space-mono-400-normal-latin-woff2

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   576.41µs   576.41µs   576.41µs   576.41µs
Clock total: 595.91µs
get-fonts-space-mono-space-mono-700-normal-latin-woff2

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   684.59µs   684.59µs   684.59µs   684.59µs
Clock total: 707.07µs
get-fonts-space-mono-space-mono-css

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1     1.00ms     1.00ms     1.00ms     1.00ms
Clock total: 1.03ms
get-js-main-js

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1     1.92ms     1.92ms     1.92ms     1.92ms
Clock total: 1.94ms
get-sw-js

Span                                                       Calls       Mean      Total        Min        Max
handler                                                       18    15.50ms   278.99ms   684.55µs    92.73ms
Clock total: 282.06ms
get-vendor-choices-11-2-4-choices-min-css

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   527.36µs   527.36µs   527.36µs   527.36µs
Clock total: 543.42µs
get-vendor-choices-11-2-4-choices-min-js

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   776.56µs   776.56µs   776.56µs   776.56µs
Clock total: 795.10µs
get-vendor-htmx-1-9-0-htmx-min-js

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   835.08µs   835.08µs   835.08µs   835.08µs
Clock total: 853.80µs
get-vendor-sortable-1-15-0-sortable-min-js

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1     1.70ms     1.70ms     1.70ms     1.70ms
Clock total: 1.75ms
post-app-monitoring-performance

Span                                                       Calls       Mean      Total        Min        Max
handler                                                        1   949.89ms   949.89ms   949.89ms   949.89ms
defn_put-performance-report!                                   1   932.23ms   932.23ms   932.23ms   932.23ms
defn_get-user-authz                                            1   622.37µs   622.37µs   622.37µs   622.37µs
defn_get-entity-by-id                                          2   980.03µs     1.96ms   616.17µs     1.34ms
defn_get-user-settings                                         1     6.03ms     6.03ms     6.03ms     6.03ms
Clock total: 949.91ms
```

</details>
