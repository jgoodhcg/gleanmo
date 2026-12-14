---
title: "Mood Tracking Roadmap"
status: draft
description: "Structured mood logging with Airtable backfill, fast check-ins, and experience sampling"
tags: [mood, esm]
priority: high
created: 2026-02-02
updated: 2026-12-14
---

# Mood Tracking Roadmap

## Work Unit Summary
- Problem / intent: Add structured mood logging with Airtable backfill and simple visualizations.
- Constraints: Preserve Airtable lineage fields and keep the entry flow lightweight.
- Proposed approach: Define schema + CRUD, build an Airtable ingester, then enable calendar heatmaps.
- Open questions: Should mood be multi-dimensional or a single scale for v1?

Introduce structured mood logging (daily or multi-entry) with full Airtable history.

## Goals
- Capture affect, energy, and contextual notes in a reusable schema.
- Import every Airtable mood entry before switching to Gleanmo-only tracking.
- Feed dashboards (streaks, correlations) and future mental health insights.

## Proposed Schema
```clojure
:mood-log/id             :uuid
:user/id                 :user/id
:mood-log/timestamp      :instant     ; allow multiple per day
:mood-log/mood           [:enum :very-low :low :neutral :good :great]
:mood-log/energy         {:optional true} [:enum :exhausted :low :medium :high]
:mood-log/stress         {:optional true} [:enum :low :medium :high]
:mood-log/tags           {:optional true} [:set :keyword] ; e.g., :social, :work, :health
:mood-log/notes          {:optional true} :string
:mood-log/activity-ref   {:optional true} :string ; link to diary entry / location
:airtable/id             {:optional true} :string
:airtable/created-time   {:optional true} :instant
```
_Adjust enums/tags once we inspect Airtable columns._

## Implementation Steps
1. **Schema + CRUD**: Add Malli schema, CRUD routes, and a compact entry form (emoji buttons + sliders).  
2. **Airtable Migration**: Export mood base, write converters (enum mapping, deterministic UUIDs, validation), and import history.  
3. **Visualization**: Enable `/app/viz/calendar/mood-log`; plan future line charts (rolling averages, energy vs. mood).  
4. **Integrations**: Consider cross-linking with meditation/exercise logs once data is centralized.

## Open Questions
- Do we track multiple mood dimensions (valence, arousal, anxiety) separately or stick to a primary scale?  
- Should tags be free-form strings (like Airtable) or enforced keywords?  
- Any need for reminders/notifications tied to mood logging?

## Experience Sampling Ideas (2026-12-14)

`mood-log` shipped with 5-point valence/arousal circumplex scales and Fibonacci stress (`src/tech/jgood/gleanmo/schema/mood_schema.clj`) plus the Airtable backfill (2026-07-31), but still uses only the generic CRUD form. Because Gleanmo already tracks active timers, symptoms, medications, nutrition, and location, adding lightweight experience sampling (ESM) can turn brief check-ins into high-context baselines.

### Three Approaches

1. **Post-timer and event-contingent check-ins** *(no new infra)*: offer an optional 1-tap prompt after stopping a timer (meditation, project, workout, reading), a dismissible home-screen check-in card after *N* waking hours with no log, or an in-app follow-up after logging a symptom or medication.
2. **Random push pings** *(stratified-random ESM)*: a daily Chime job in `worker.clj` schedules *N* random times inside waking hours (`user/time-zone`) and delivers them over the Web Push stack planned in [043-pwa-experience.md](./043-pwa-experience.md) and [086-recurring-tasks.md](./086-recurring-tasks.md). Record trigger provenance (`:spontaneous`, `:random`, `:post-timer`, `:follow-up`) and skipped/missed prompts so unbiased random baselines stay distinct from self-initiated logs.
3. **Custom short-term experiments** *(later)*: temporary 1–2 week protocols with 2–3 typed questions (e.g., focus, flow, mind-wandering, hunger) that auto-attach active running timer(s) and `:user/current-location-id`.

### 10-Second Check-In Screen

- Dedicated `/app/check-in` page instead of the generic CRUD form: thumb-friendly tap targets (or a single-tap 5×5 valence×arousal grid) plus a 1-tap stress row, pre-filled context chips (running timer, location), collapsed notes, and an explicit **Busy / Skip** button so non-response is recorded cleanly.
- Can share the offline cache-first PWA shell from [093-inbox-quick-capture.md](./093-inbox-quick-capture.md) so tapping a notification opens instantaneously.

### Open Questions (Experience Sampling)
- Start with mood-only ESM (`mood-log` + provenance/prompt entity) or a generalized `sample-protocol` / `experience-sample` pair?
- Which trigger to build first: post-timer/in-app check-ins, or stratified-random Web Push once push lands?
