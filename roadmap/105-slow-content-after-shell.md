---
title: "Slow Content After the Shell"
status: active
description: "The shells from 098 paint fast, but the regions you act on still take 1–5s in prod; attribute each deferred region's cost, rank the regions, and fix the queries behind them"
created: 2026-10-25
updated: 2026-11-04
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

### Prod comparison (pending deploy)

After the deploy, persist and reset the dashboard, then repeat the baseline
sequence: open the workout page, wait for recent sessions, Start session,
Start set, log a line, End session. Record the snapshot here against both
baselines above: 11-02 for the fresh session and idle recent sessions, 11-04
for the active session with lines and the untouched regions. Expected: the
active shell well under 100ms of query time, the deferred form in the low
hundreds of ms, recent sessions under 0.5s. The active session with lines
should drop from 4–6s per request to well under 1s, because `lines-for-sets`
is now parent-driven and the exercise list is read once from the attribute
index.

## Progress

- Completed: baseline recorded (2026-10-25)
- Completed: workout screen — fresh-session shell defers the log form;
  memory, exercise list, sets/lines and recent sessions rewritten (2026-11-02,
  local benchmark above; prod comparison pending)
- Completed: second pre-deploy prod baseline covering the active session with
  lines and the untouched regions (2026-11-04, SHA f50d0fc6)
- Next action: prod snapshot for the workout screen after deploy; then step 0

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
