---
title: "Soft or Variable Event Times"
status: draft
description: "Calendar events whose start or end is soft: movable within a window, approximate, or firm on one edge only. Schema shape undecided; project logs are an open question"
created: 2026-12-03
updated: 2026-12-03
tags: [calendar, schema, crud, ux]
priority: medium
---

# Soft or Variable Event Times

## Intent

A calendar event's time today is either all-day or exact. `calendar-event/beginning`
and `/end` are instants, and the day-cell modal creates all-day events only. There
is no way to say "sometime Tuesday afternoon", "around 3", or "starts at 9, runs
until it's done" without picking a precise time that overstates what is known.

This unit adds a way to record that an event's start or end is **soft**: real, but
not pinned to the minute. The calendar can then hold plans that are not yet fixed,
and later comparisons ([108-time-align.md](./108-time-align.md)) can tell an
intention from a commitment.

**Nothing below is decided.** The user asked to capture the idea (2026-12-03).
Every shape under Specification is a candidate, and Open Questions chooses between
them.

## What "soft" could mean

| Meaning | Example | What the record must carry |
|---|---|---|
| **Movable** | "Dentist sometime Tuesday afternoon" | The earliest and latest the event can sit, plus its length |
| **Approximate** | "Left the party around 11" | A nominal time, and how far off it may be, or just "this edge is not exact" |
| **One firm edge** | "Starts at 9, runs until it's done" | Firmness per edge, not per event |

For a calendar event the likely reading is "movable". For a project log it would
be "approximate" (the exact start was not captured). That difference is why
project logs are an open question rather than a yes.

## Specification (candidates, not decided)

Every candidate adds optional attributes only. `beginning`, `end`, and `all-day`
keep their meaning, existing documents stay valid, and no migration is needed
("add, don't rewrite" in `AGENTS.md`).

### Patterns this proposal follows

- `calendar-event/beginning` and `/end` are already optional
  (`schema/calendar_event_schema.clj`), and `all-day` is an existing coarse-time
  flag. Soft time extends the same idea: less precision than an instant.
- `plan-item` ([108-time-align.md](./108-time-align.md), decision 6) already
  stores degrees of pinnedness on one entity: anchored `[beginning, end)`, budget,
  or day only. It is the closest in-repo precedent.
- `exercise-set/auto-started` and `auto-ended` (`schema/exercise_schema.clj`)
  mark edges the user did not observe. They are the precedent for a per-edge flag.
- `plan-item/budget` with `budget-unit [:enum :minutes]` is the model if a slack
  duration is stored (measured-value rule in `AGENTS.md`).
- Duration is never stored. A movable event's length is derived from its nominal
  `[beginning, end)`.

### New conventions (none of these exist today)

- A `*-soft` boolean. The naming follows the state-word rule (`all-day`,
  `sensitive`), but no schema has a softness attribute yet.
- `window-beginning` / `window-end`. These reuse the interval vocabulary
  (`beginning`/`end`), but a second interval on one entity is new.
- A `time-precision` enum, if Candidate C is chosen.

### Candidate A: soft edges (flags)

```clojure
[:calendar-event/beginning-soft {:optional true} :boolean]
[:calendar-event/end-soft       {:optional true} :boolean]
```

- `beginning` and `end` stay the nominal instants. A flag says that edge can move
  or is not exact. It does not say by how much.
- Covers "approximate" and "one firm edge" directly, and "movable" only loosely.
- Smallest change: two optional booleans, one rule ("a soft edge needs that
  edge").
- Variant, if "by how much" turns out to matter: a slack per edge
  (`beginning-slack` with `beginning-slack-unit`).

### Candidate B: movable window

```clojure
[:calendar-event/window-beginning {:optional true} :instant]
[:calendar-event/window-end       {:optional true} :instant]
```

- The event may sit anywhere in `[window-beginning, window-end)`.
  `beginning`/`end` hold the nominal time.
- Covers "movable" exactly. It is the shape scheduler-style apps use.
- Needs a write-time rule in `schema/rules.clj`:
  `window-beginning <= beginning < end <= window-end`.
- A window may cross days. A day's events are then "nominal events that day" plus
  "any window overlapping that day", which is the overlap logic 010's multi-day
  events also need.
- No automatic scheduling (see Scope).

### Candidate C: time precision

```clojure
[:calendar-event/time-precision {:optional true}
 [:enum :minute :hour :part-of-day :day]]
```

- One field for both edges. `:day` is what `all-day` already means.
- `:part-of-day` needs a morning / afternoon / evening value, so it likely needs
  a second field. As with all-day, `beginning` would hold the start of the bucket
  in the record's zone.
- Easiest to enter on a phone ("morning" instead of a time), but it cannot
  express "one firm edge" or a window.
- `all-day` stays as is; a rule keeps the two from contradicting each other.

### Rendering (any candidate)

- Reuse the "intention" language 108 mapped for Spacedash v1: a dashed outline in
  a text-safe accent, no bold fill. A soft edge is not a commitment, so it should
  read the way a planned block reads. Do not invent a per-screen variant; if a new
  treatment is needed, add it to `.interface-design/system.md` and its Decisions
  table.
- Text: a soft time carries a marker in list views (`~3:00 PM`, `Tue afternoon`)
  through `crud/views/formatting.clj`.
- The year grid renders one tile per day (`app/calendar.clj`), so a soft time of
  day changes at most the tile's label. Only a window that crosses days
  (Candidate B) changes which days get a tile.

### Reads and writes affected

- `dashboard-upcoming-events` (`db/queries.clj`) orders by `beginning`, falling
  back to `::sm/created-at`, and drops events that are not after now. Decide where
  a soft event sorts and when it counts as past (Open Questions).
- `get-events-for-user-year` (`db/queries.clj`) filters on `beginning` in
  application code. Same decision for a crossing window.
- Generic CRUD: `crud/forms/inputs.clj`, `crud/forms/converters.clj` (the
  `:instant` converter parses in the record's zone per
  [104-recorded-time-zone.md](./104-recorded-time-zone.md)), and
  `crud/views/formatting.clj`. Any custom input carries `data-original-value`.
- `schema/rules.clj` `checked-entities`: the cross-field rules of the chosen
  candidate.
- Agent API: `:calendar-event` is in an `api/access.clj` group. Confirm
  `/api/v1/openapi.json` and `/types` describe the new fields.

## Validation

- [ ] Unit: `schema/rules.clj` rejects the invalid combinations of the chosen
      shape (B: a nominal edge outside its window; A: a soft flag with no such
      edge).
- [ ] Existing `calendar-event` documents validate unchanged; no migration.
- [ ] Unit: `dashboard-upcoming-events` and `get-events-for-user-year` place a
      soft event per the ordering decision.
- [ ] E2E: create a soft event through the form, then see it with the soft
      treatment on the calendar and the home upcoming list. Add the case to the
      matching `e2e/scripts/test-*.ts`.
- [ ] `just e2e-shot-series` before and after (UI change).
- [ ] `just validate` and `just e2e-test-all` before committing.

## Scope

- **Calendar events only** unless Open Questions says otherwise. Names stay
  `<entity>/…`, so adding the same fields to `project-log` later is additive.
- **No automatic scheduling.** Nothing picks the real time for a movable event.
  The user sets the nominal time and can firm it up (remove the window or flags)
  in the edit form.
- **No recurrence** and **no multi-day events** (both in
  [010-calendar.md](./010-calendar.md)). A crossing window depends on that work;
  it does not do it.
- **No change to `beginning`, `end`, or `all-day`**, and no rewrite of existing
  values.
- **No new visual language** outside `.interface-design/system.md`.

## Context

- Schema: `src/tech/jgood/gleanmo/schema/calendar_event_schema.clj`
  (`beginning`, `end`, `all-day`, `time-zone` are all optional).
- Year grid and day-cell modal: `src/tech/jgood/gleanmo/app/calendar.clj`. The
  modal posts a hidden `all-day=true` and builds `beginning` at local midnight in
  the user's zone. A time of day is set through `calendar-event/crud-routes`
  (`src/tech/jgood/gleanmo/app.clj`).
- Reads: `dashboard-upcoming-events` and `get-events-for-user-year` in
  `src/tech/jgood/gleanmo/db/queries.clj`.
- Write-time rules: `src/tech/jgood/gleanmo/schema/rules.clj`
  (`checked-entities`, `write-errors`).
- Per-edge provenance precedent: `exercise-set/auto-started` and `auto-ended` in
  `src/tech/jgood/gleanmo/schema/exercise_schema.clj`.
- Related units: [010-calendar.md](./010-calendar.md) (parent: multi-day events,
  iCal import), [108-time-align.md](./108-time-align.md) (plan modes; calendar
  events as a possible future overlay or plan source),
  [104-recorded-time-zone.md](./104-recorded-time-zone.md) (a new instant is
  interpreted in the record's zone).

## Open Questions (draft only)

1. **Which meaning, and which candidate?** Movable (B), approximate (A), one
   firm edge (A), or coarse buckets (C). They can combine (B on top of A), but v0
   should ship one.
2. **Project logs too?** If yes, the meaning there is "approximate" (Candidate
   A). `auto-started` already covers a fabricated edge; a soft edge is the weaker
   claim "this edge exists but is not exact".
3. **Coarse buckets:** are morning / afternoon / evening useful on their own, or
   does soft time need a clock time plus slack?
4. **Ordering and expiry:** does a soft event sort and expire by its nominal time
   or by its window? "Upcoming" on the home page drops events before now.
5. **External calendars.** RFC 5545 has no soft-time property. `TRANSP`
   (free or busy) and `STATUS:TENTATIVE` are the nearest analogues and mean
   something else. Proposal: 010's iCal import treats every external event as
   firm, and any future export writes the nominal `beginning`/`end`. Confirm, or
   map `TENTATIVE` to soft.
6. **108 interaction:** when calendar events are overlaid or imported as plans, a
   soft event should render as intention (dashed) and never be scored as a start
   slip. Confirm when 108 resumes.
7. **Entry point:** is softness set from the day-cell modal (all-day only today),
   from the generic edit form, or both?

## Notes

- 2026-12-03: Captured from the user's request, verbatim: "I wanna add to the
  roadmap a an ability to add like soft or or sort of variable beginning and end
  times. I don't know if I would do it to project logs, but I'm thinking of it
  for calendar events." No design decisions were made. This unit records the idea
  and its open questions.
