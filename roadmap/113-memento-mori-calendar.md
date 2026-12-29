---
title: "Memento Mori Calendar (Life in Weeks)"
status: draft
description: "One page showing a whole life as a grid of weeks (100 rows of 52), with lived weeks filled, the current week marked, and broad life events (periods and milestones) drawn on top; experimental draft built in a worktree for review"
created: 2026-12-23
updated: 2026-12-28
tags: [calendar, schema, visualization, experimental]
priority: low
---

# Memento Mori Calendar (Life in Weeks)

## Intent

Show the user's whole life on one screen as a grid of weeks.
Each row is one year of age and each square is one week.
Weeks already lived are filled, the current week is outlined, and future weeks are empty.
Broad life events sit on top: periods such as "lived in Chicago", "college", or "job at X" color their weeks, and milestones such as "married" or "moved" mark one week each.

The point is perspective: how much is behind, how much may be ahead, and what filled the weeks so far.
This is experimental.
The first slice was built autonomously in a worktree so the user can react to something real.

## Specification

### The page: `/app/calendar/life`

Built in this draft (`src/tech/jgood/gleanmo/app/life_calendar.clj`):

- Header: title "Life in Weeks", a one-line explanation, a secondary **Birth date** button (to the account page), and a primary **Add life event** button (to the generic CRUD form).
- Three KPIs: weeks lived, weeks to 100, and share lived.
- The grid: 100 rows by 52 columns, server-rendered with Rum and plain CSS (`.sd-life-row` in `resources/tailwind.css`).
  Rows are labeled every 5 years, with extra space above each decade.
  The grid grows past 100 rows if today or an event reaches further.
- Cells:
  - Future week: `--sd-row` (the heatmap's empty cell).
  - Lived week: a neutral `--sd-sub` mix.
  - Week inside a period: the category accent. A period's future weeks (a planned end date) use the accent at 40%.
  - Week with a milestone: an ink dot in the cell.
  - Current week: 2px ink outline. It does not blink, because the current week is not a running item (system.md rule 2).
  - Cells with an event or the current week carry a `title` tooltip ("Week of Jun 3, 2009 · age 9 · Example City").
- Below the grid: a **Periods** list and a **Milestones** list, each row linking to the event's edit form.
  This list is the accessible equivalent of the grid, which has `role="img"` and a summary `aria-label`.
- Empty states:
  - No birth date: an empty-state panel with a **Set birth date** button. No grid.
  - Birth date but no events: the grid, plus an empty-state panel inviting the first event.

Navigation: a "life in weeks" link under Review in the menu (desktop column and phone More page), and a card under Purpose-built screens on Manage Entities.

### Week math (`src/tech/jgood/gleanmo/life_calendar/weeks.clj`)

Pure functions over `LocalDate`, covered by `test/tech/jgood/gleanmo/test/life_calendar/weeks_test.clj`.

- Each row starts on a birthday.
  A date's row is its age in whole years (`java.time.Period`), and its column is the whole weeks since the last birthday.
- A year of age is 52 weeks plus 1 or 2 days.
  Those extra days fold into week 52, so the last cell of each row covers 8 or 9 days.
  This keeps every row aligned to a birthday.
  The alternative, a continuous count of 7-day weeks since birth, lets rows drift about a day per year away from birthdays.
- Leap-day birthdays follow `Period`: in a non-leap year, the new row starts on March 1.
- Event spans:
  - A milestone covers one cell. A milestone before birth is not drawn.
  - A period covers its beginning through its end. An ongoing period (no end) runs to today.
    A part before birth is clipped. A period that ended before birth is not drawn.
    An ongoing period that starts in the future covers its first week only.
- Overlapping periods (a job inside a city): the **shortest covering period colors the week**, as the most specific description of it.
  Ties go to the period that started first.
  The lists below the grid still show every period.

### Proposed life-event schema (implemented)

`src/tech/jgood/gleanmo/schema/life_event_schema.clj`, registered as `:life-event`:

```clojure
[:map {:closed true}
 [:xt/id :life-event/id]
 [::sm/type [:enum :life-event]]
 [::sm/deleted-at {:optional true} :instant]
 [::sm/created-at :instant]
 [:user/id :user/id]
 [:life-event/label {:crud/priority 1} :string]
 [:life-event/category {:crud/priority 2}
  [:enum :place :education :work :relationship :other]]
 [:life-event/day       {:optional true, :crud/priority 3} :local-date] ; milestone
 [:life-event/beginning {:optional true, :crud/priority 4} :local-date] ; period
 [:life-event/end       {:optional true, :crud/priority 5} :local-date] ; period, absent while ongoing
 [:life-event/color     {:optional true, :crud/clearable true, :crud/priority 6} ; override
  [:enum :red :orange :yellow :green :cyan :blue :violet :pink]]
 [:life-event/notes     {:optional true, :crud/priority 7} :string]
 [:life-event/sensitive {:optional true} :boolean]]
```

Write-time rules in `schema/rules.clj` (`life-event-errors`), checked on every create and update:

- Exactly one of `day` or `beginning`.
- `end` only with `beginning`.
- `end` not before `beginning`.

Field-by-field rationale:

| Field | Rationale | Pattern followed |
|---|---|---|
| `:xt/id` … `:user/id` | Standard opening fields with `:closed true`. No `sm/legacy-meta`, because this is a new entity. | `location_schema.clj`, `calendar_event_schema.clj`; AGENTS.md "Legacy meta fields" |
| `label` | Required display name, priority 1. | Every entity's `<entity>/label` |
| `category` | Drives the color of a period. Five members, because the palette has four accents (a1–a4) plus `--sd-sub`, and `warn` is reserved for running and destructive states. | `calendar-event/color-neon` gives events a color, but as a raw color choice. A category says what the event *is*, and the color follows from it. |
| `day` | A milestone is a point event, so it gets one field. `:local-date` because life events are remembered to the day or coarser, and an instant would invent a time of day and a zone nobody recorded. | `nutrition-day/day` and `activity-observation/day` (date-only point fields) |
| `beginning` / `end` | A period is an interval. An absent `end` means ongoing, the same way an open `calendar-event` or a `symptom-episode` without an end reads. | AGENTS.md: `beginning`/`end` for intervals (`symptom-episode/beginning`, `calendar-event/beginning`) |
| `color` | Optional override, approved by the user on 2026-12-28. It recolors a period, or a milestone's dot; empty means the category color (period) or ink (milestone). Named colors, because each has a light and a dark shade that stays readable. | `calendar-event/color-neon` (named color enum, without the `-neon` suffix) |
| `notes` | Free text. | `location/notes`, `symptom-episode/notes` |
| `sensitive` | Some eras are private (a relationship, a health period). The existing sensitive filter hides them unless the user opts in. | `location/sensitive`, `calendar-event/sensitive`; filtered by `all-for-user-query` |

New conventions this introduces. Each needs the user's sign-off:

1. **`beginning` and `end` as `:local-date`.**
   Every existing `beginning`/`end` is an `:instant`.
   Generic code that finds fields by the name `beginning` treats them as instants: the CRUD list's time column (`crud/views.clj` `build-time-display`), the home timeline (`app/overview.clj` `activity-time`), and relation labels (`db/relation_labels.clj`).
   `life-event` is in none of those type lists, and `as-instant` returns nil for a `LocalDate` instead of throwing, so nothing breaks today.
   The CRUD list shows no time column for life events, though.
   Alternative: goal's `starts-on`/`ends-on` naming (`goal_schema.clj`), which keeps "`-on` means a local date".
   It was rejected because a goal's window is a counting rule, not something that happened, and AGENTS.md names `beginning`/`end` for intervals.
2. **No `kind` field: the shape says milestone or period.**
   Which field is present (`day` or `beginning`) is the positive fact, as in 112's soft-edge ranges (`112-soft-event-times.md`, "the range is the positive fact").
   The cost is that the generic CRUD form shows all three date inputs, and the rules reject wrong combinations.
3. **No time zone field.**
   Local dates need none.
   This differs from `goal/time-zone`, which exists because goals count instants.

Not built (proposals only):

- `life-event/date-precision [:enum :day :month :year]`, so "summer 2009" or "around 1998" is not stored as a fake exact day.
  The grid would draw an imprecise edge softly.
  This overlaps with 112's soft times; decide them together.
- `life-event/location-id :location/id`, linking a "place" period to an existing location.
- A planned/future flag. Today a future `end` already draws faded, so it may be unnecessary.

### Birth date

The user entity had no birth date.
This draft adds the least invasive option:

- `[:user/birth-date {:optional true} :local-date]` in `user_schema.clj`. It is optional and additive, so existing user documents stay valid and no migration is needed.
- A date input on the account page (`app/user.clj` `edit-form`), with `data-original-value`.
- `edit!` writes it only when the form posts the field. A blank value removes it (`:db/dissoc`), and an unparseable value is ignored rather than failing the whole save.
  `user-test` covers set, ignore, absent, and clear.
- `:user` belongs to no API permission group, so the birth date is not reachable through the agent API.

Alternatives considered: a setting on the life page itself (one more custom form), or a "born" milestone life event (it would make the grid depend on one specific event existing).

## Validation

Done in this draft:

- [x] Unit: week math, leap-day birthdays, event spans, overlap resolution, grid growth (`life-calendar.weeks-test`).
- [x] Unit: schema validation and write rules for `life-event` (`life-calendar.weeks-test`).
- [x] Unit: page renders the birth-date prompt, the empty-events state, and events; the create path rejects a two-shape event (`app.life-calendar-test`).
- [x] Unit: account form sets, keeps, and clears the birth date (`app.user-test`).
- [x] Both new namespaces are required in `test/tech/jgood/gleanmo/test.clj`.
- [x] `just check` and `clj -M:dev test` (full suite) pass.

Still to do, all needing the user's dev server:

- [ ] `just e2e-shot-series`. The manifest gained `calendar-life`.
- [ ] `just e2e-test smoke`. It now loads `/app/calendar/life`, the life-event CRUD list, and the new-event form.
- [ ] Visual check: phone and desktop, light and dark, and the Ice palette (system.md "Applying v1 to a screen", step 6). On a phone, cells are about 5px wide.
- [ ] Create, edit, and delete a life event through the generic CRUD form, including a rule rejection (both `day` and `beginning` set). Check that the form shows the error usefully.

## Scope

- No data import and no derived eras (from locations, projects, or books).
- No agent API access. `life-event` is in no permission group in `api/access.clj`, so it is unreachable through the API.
- No click-to-create on a cell, and no per-cell detail view.
- No life-expectancy setting. 100 rows is a constant (`weeks/default-rows`).
- No change to `.interface-design/system.md` yet. See Open Questions 4.

## Context

- Parent and neighbors: [010-calendar.md](./010-calendar.md) (year calendar), [112-soft-event-times.md](./112-soft-event-times.md) (imprecise times).
- Code: `src/tech/jgood/gleanmo/app/life_calendar.clj`, `life_calendar/weeks.clj`, `schema/life_event_schema.clj`, `app/life_event.clj`, `schema/rules.clj`, `app/user.clj`, `resources/tailwind.css` (`.sd-life-row`).
- Wiring: `schema.clj` (id and schema), `app.clj` (CRUD routes, `/calendar/life`, `db-viz-supported-types`), `app/dashboards.clj`, `app/shared.clj` (menu link), `ui/icons.clj` (`:life-event` → calendar-days), `e2e/scripts/test-smoke.ts`, `e2e/scripts/manifest.ts`.
- Reads go through `db/all-for-user-query`, which applies the sensitive filter.
  The page needs every life event, so this is not the fetch-all-then-filter anti-pattern.
  The volume is small (dozens of documents).

## Progress

- Checkout: worktree branch `worktree-agent-af08c988789c6a9ed`, based on `f5b9a28`.
- Completed: schema, rules, birth date, page, navigation, unit tests, smoke and manifest entries.
- Remaining: e2e and visual validation, and the user's decisions below.
- Validation: `just check` passed. `clj -M:dev test` passed (280 tests, 2,822 assertions).
- Blockers: user review.
- Next action: user starts `just dev`, opens `/app/calendar/life`, sets a birth date, adds a few events, and answers the open questions.

## Open Questions (draft only)

1. **Keep `beginning`/`end` as `:local-date`, or use `starts-on`/`ends-on`?** (New convention 1.)
2. **Milestone vs period by field presence, or an explicit `kind` enum?** (New convention 2.) An explicit kind would let the form hide irrelevant inputs later.
3. **Categories.** Is `place / education / work / relationship / other` the right vocabulary? Where do health, family (children), and travel go? Each category beyond five has to share a color.
4. **Design system.** The grid departs from the heatmap spec in two ways: lived weeks get a neutral fill, and periods use category accents instead of a1 opacity steps. Approve and record it in system.md's Decisions table, or restyle (for example, periods as a thin colored underline and lived weeks as a1).
5. **Overlaps.** Is "shortest period wins" right? The alternative is a lane per category: thin stacked bars under each row instead of a cell fill.
6. **Row model.** Is a birthday-aligned row with a folded 8–9-day last week acceptable, or should each row be 52 or 53 true weeks?
7. **Horizon.** Default set to 100 years on 2026-12-28 (was 90). Still open: should it also be a user setting (the "weeks to 100" KPI follows it)?
8. **Fuzzy dates.** Build `date-precision` now, or wait for 112's decision on soft times?
9. **API.** Should life events join an API permission group (for example, the existing calendar group) so an agent can help backfill a life history?
10. **Birth date placement.** Is the account page the right home, or should the life page edit it inline?

## Next steps (candidates)

- Click a cell to add an event prefilled with that week.
- Derive candidate eras from existing data (location history, long projects) as suggestions, never automatic writes.
- A decade-zoom or year-zoom view with month labels.
- Mark the weeks covered by Gleanmo's own logging (the quantified-self era) as a reference band.

## Notes

- 2026-12-23: requested by the user via the coordinating session, verbatim: "spawn a work tree item to implement a a draft for review of a memento mori calendar to like see your full life and even include an idea about like a schema for like like broad events to represent on this calendar. This is kind of experimental, so that's why it's a work tree."
- 2026-12-23: the draft was built autonomously. Every open choice took the default recorded above, for the user to review.
