---
title: "Soft or Variable Event Times"
status: draft
description: "Calendar events whose beginning and end each carry a range of possible times until the user records the actual times after the event; schema, visualization, and iCal mapping are open"
created: 2026-12-03
updated: 2026-12-14
tags: [calendar, schema, crud, ux, design]
priority: medium
---

# Soft or Variable Event Times

## Intent

A calendar event's time is all-day or exact.
`calendar-event/beginning` and `/end` are single instants (`schema/calendar_event_schema.clj:16-17`).
No field can say "they arrive between 6 and 8".

This unit lets each edge of an event carry a **range** of possible times.
The user records the actual times by hand after the event.

## Requirements (from the user, 2026-12-14)

1. The beginning can carry a range of times, and the end can carry a range too.
2. Before the event, the actual time of an edge can be unknown.
3. After the event, the user can set the actual times on the same event.
4. The calendar must show the event with a range on each edge.
   It must not show a definite start and end.
5. The schema, the visualization, and the iCal interaction are open.
   This unit defines them.

Example: people are coming over on Saturday.
Arrival and departure are unknown in advance.
After they leave, the user sets both times.

Status is `draft`.
Everything under Specification is a proposal with a recommendation.
Nothing there is a decision.

## Specification (proposal)

### Data model: a range per edge

```clojure
;; Existing. Each stays the best single estimate.
[:calendar-event/beginning {:optional true} :instant]
[:calendar-event/end       {:optional true} :instant]

;; New.
[:calendar-event/beginning-earliest {:optional true} :instant]
[:calendar-event/beginning-latest   {:optional true} :instant]
[:calendar-event/end-earliest       {:optional true} :instant]
[:calendar-event/end-latest         {:optional true} :instant]
```

- An edge is soft when its range is present.
  An event with no range is a firm event.
  The unit needs no `soft` boolean, because the range is the positive fact.
- `beginning` and `end` keep their role as the best single estimate.
  Every existing reader uses them and stays unchanged.
- One range alone gives one soft edge: "arrives between 6 and 8, leaves at 10".
- The two ranges are independent.
  When they overlap, the length of the event is unknown, and that is allowed.

Write-time rules, in `schema/rules.clj`:

- A range has both bounds or neither.
- Each range must contain its edge: `beginning-earliest <= beginning <= beginning-latest`, and the same for `end`.
- A range is not allowed on an all-day event.
  `all-day` has no time of day to be unsure about.

Lifecycle:

| State | Stored | Drawn as |
|---|---|---|
| Unsettled | Best estimate plus one or two ranges | Soft edge or edges |
| Settled | Actual `beginning` and `end`, no ranges | Firm event |

- To settle an event, the user sets `beginning` and `end` to the actual times and removes the ranges.
  The generic edit form is the v0 path.
- XTDB keeps document history, so the earlier range stays recoverable.
  108 uses the same argument for in-place replanning (`108-time-align.md:99`).
- A past event that still has a range is unsettled.
  "Unsettled and past" is a scan for a present `beginning-latest` before now, so it needs no absence query.

Patterns and conventions:

- Followed: the `beginning`/`end` vocabulary (`AGENTS.md`, "Temporal fields and imported values").
- Followed: a sparse positive fact for a real state, like `<entity>/running` (`AGENTS.md`).
- Followed: instants render in the record's `time-zone` ([104-recorded-time-zone.md](./104-recorded-time-zone.md)).
- Followed: additive optional attributes, so no migration ("add, don't rewrite", `AGENTS.md`).
- New: a bound attribute on an edge (`-earliest`, `-latest`).
  No schema has one today.

### Visualization

Verified facts (2026-12-14):

- The calendar has one surface: the year grid at `/app/calendar/year` (`app.clj:700`).
- The year grid is desktop only (`app/calendar.clj:161-168`).
- An event is a label chip on the local date of its `beginning`.
  Each cell shows at most three chips (`app/calendar.clj:70-79`, `:146-155`).
- A chip has a 2px left border in the event's accent color (`app/calendar.clj:15-23`).
- No calendar surface draws a time of day.
- 108's `/app/plan` day page is the one planned time-of-day timeline.
  108 names calendar events as a possible read-time overlay (`108-time-align.md:138`).
- No other work unit plans a time-of-day calendar view.
  The check was a search of `roadmap/*.md` for day, week, and month views on 2026-12-14.

Proposal, in three parts:

1. **Year grid (exists).**
   Mark a soft event on its chip, for example with a dashed left border.
   The year grid cannot show a time-of-day range.
2. **Time-of-day surface (does not exist).**
   Draw the possible extent, `[beginning-earliest, end-latest]`, as three segments:
   - Uncertain start: `[beginning-earliest, beginning-latest]`
   - Certain core: `[beginning-latest, end-earliest]`
   - Uncertain end: `[end-earliest, end-latest]`

   When the ranges overlap there is no certain core.
   Draw the full extent as uncertain in that case.
   Candidate surfaces: 108's plan timeline, a new day or week calendar view, or both.
3. **Text (home upcoming list, CRUD list, tooltips).**
   Two soft edges: "6–8 PM → 9–11 PM".
   One soft edge: "6–8 PM → 10 PM".

Design rules:

- Mockups come before implementation, as in 108 and 094.
- 108 draws "intention, not fact" as a dashed 2px outline with no fill (`108-time-align.md:206`).
  An unsettled range carries the same meaning, so the uncertain segments should reuse that family.
- A new visual primitive must be added to `.interface-design/system.md` and its Decisions table.
- If the user chooses a new calendar view, split that view into its own work unit.

### iCal (RFC 5545)

Verification status: no statement in this section was checked against the RFC text.
The statements come from the agent's knowledge of RFC 5545 on 2026-12-14.
Confirm each statement at design time.

- RFC 5545 has no property for a range on a start or end time.
- `STATUS:TENTATIVE` says the event itself is uncertain.
  `TRANSP` says whether the event blocks time.
  A soft event is certain to happen, so neither property fits.
- `DTSTART` and `DTEND` take one value each.
  A DATE value means all-day.

Gleanmo has no iCal import or export today.
The check was a search of `src` and `dev` for `BEGIN:VEVENT`, `VCALENDAR`, and `.ics` on 2026-12-14.

Candidate export mappings:

| Option | Writes | Cost |
|---|---|---|
| a | Nominal `beginning` and `end` as `DTSTART` and `DTEND` | The range is lost |
| b | DATE values when the possible extent stays in one day | Reads as all-day in other clients |
| c | The range in non-standard `X-` properties beside option a | Only Gleanmo reads them back |

- Recommendation: option a with option c for files that Gleanmo produces.
- Import: 010 phase 4 maps `DTSTART` to `beginning` and `DTEND` to `end`.
  External feeds carry no range, so every imported event is firm.
- 010 renders imported events read-only (`010-calendar.md:166`).
  A subscribed event therefore cannot be soft in Gleanmo under the current 010 plan.

### Reads and writes affected

Line numbers were checked on 2026-12-14.

- `dashboard-upcoming-events` (`db/queries.clj:1062`) orders by `beginning` and falls back to `::sm/created-at`.
  It keeps only events after now.
  A required best estimate keeps this query unchanged.
- `get-events-for-user-year` (`db/queries.clj:1719`) filters on `beginning`.
  `year-calendar` groups by the local date of `beginning` in the user's zone (`app/calendar.clj:146-155`).
  Both stay unchanged under the same condition.
- `checked-entities` (`schema/rules.clj:13`) does not list `calendar-event` today.
  Add it with the range rules.
- Forms: `crud/forms/inputs.clj`, `crud/forms/converters.clj`, `crud/views/formatting.clj`.
  A custom range input must carry `data-original-value`.
- Agent API: `:calendar-event` is in a permission group (`api/access.clj:32`).
  Confirm that `/api/v1/openapi.json` and `/types` describe the new fields.
  Confirm that range rule errors surface on `dry_run`.

## Validation

- [ ] Unit: `schema/rules.clj` rejects a range with one bound, an edge outside its range, and a range on an all-day event.
- [ ] Existing `calendar-event` documents validate unchanged, with no migration.
- [ ] Unit: a settled event reads as firm in `dashboard-upcoming-events` and `get-events-for-user-year`.
- [ ] Unit: the chosen iCal export mapping produces the expected `.ics` fixture.
- [ ] E2E: create a soft event, see it marked on the year grid, settle it, and see it firm.
- [ ] E2E on the chosen time-of-day surface: both uncertain segments and the core render, and overlapping ranges render with no core.
- [ ] `just e2e-shot-series` before and after.
- [ ] `just validate` and `just e2e-test-all` before committing.

## Scope

- Calendar events only, unless Open Questions says otherwise.
  Names stay `<entity>/…`, so the same fields can be added to `project-log` later.
- No automatic scheduling.
  No code picks the actual times.
  The user sets them.
- No prompt to settle past events in v0.
- No recurrence and no multi-day rendering (both in [010-calendar.md](./010-calendar.md)).
- No change to `beginning`, `end`, or `all-day`, and no rewrite of stored values.
- No new visual primitive outside `.interface-design/system.md`.

## Context

- Schema: `src/tech/jgood/gleanmo/schema/calendar_event_schema.clj`.
- Year grid and day-cell modal: `src/tech/jgood/gleanmo/app/calendar.clj`.
  The modal creates all-day events only (`app/calendar.clj:239`).
- Generic CRUD routes: `src/tech/jgood/gleanmo/app.clj:583`.
- Queries: `src/tech/jgood/gleanmo/db/queries.clj`.
- Rules: `src/tech/jgood/gleanmo/schema/rules.clj`.
- Forms and list text: `src/tech/jgood/gleanmo/crud/forms/inputs.clj`, `crud/forms/converters.clj`, `crud/views/formatting.clj`.
- Design system: `.interface-design/system.md`.
- Parent unit and neighbors: [010-calendar.md](./010-calendar.md), [108-time-align.md](./108-time-align.md), [104-recorded-time-zone.md](./104-recorded-time-zone.md).

## Open Questions (draft only)

1. **Where is the range drawn?**
   108's plan timeline, a new day or week calendar view, or both.
   This is the largest open item, because no time-of-day calendar surface exists.
2. **Is the best estimate required when a range exists?**
   Recommendation: yes, and the form defaults it.
   Existing readers key on `beginning`.
   Alternative: `db/mutations.clj` fills `beginning` with the range midpoint, as it derives `running`.
3. **How is "no idea when" recorded?**
   Recommendation: a range as wide as the day.
   `all-day` has no time to settle later.
4. **May a range cross midnight?**
   Recommendation: allowed in data.
   v0 shows the event on the day of `beginning` only.
5. **Form design.**
   Four more instant inputs are heavy on a phone.
   Candidates: a "soft" switch that reveals the range inputs, or a custom range input.
   Decide from mockups.
6. **iCal export.**
   Confirm the RFC 5545 statements above.
   Choose option a with option c, and decide whether to offer option b.
7. **Project logs too?**
   A logged interval with an uncaptured edge has the same shape.
   `auto-started` and `auto-ended` already mark a fabricated edge (`schema/exercise_schema.clj:57-78`).
   The user has not decided.
8. **108 interaction.**
   An unsettled event must draw as intention and must not count as a start slip.
   Confirm when 108 resumes.

## Notes

- 2026-12-03: captured from the user's request, verbatim: "I wanna add to the roadmap a an ability to add like soft or or sort of variable beginning and end times. I don't know if I would do it to project logs, but I'm thinking of it for calendar events."
- 2026-12-14: the user described the model.
  Verbatim excerpts:
  - "…the beginning and the end could have a range of times that before the event we might not know, but that after the event we could set"
  - "…I would want to see it in a calendar as sort of this not this thing with a definitive start and end time, but something that has sort of like a range for those two things, and that's represented visually as such"
  - "…part of the roadmap's gonna be like fleshing out what the schema is and the visualization of it and how it interacts with standards like iCal"
- 2026-12-14: effect of that description.
  The meaning is settled: a range on each edge, settled by hand after the event.
  The 2026-12-03 candidates are dropped, because none of them carries a range per edge.
  The dropped candidates are soft-edge flags, their slack variant, a movable window, and a precision enum.
  The schema, the visualization, and the iCal mapping stay open by the user's direction.
- 2026-12-14: checked the calendar code.
  The year grid is the only calendar surface, and it draws no time of day.
