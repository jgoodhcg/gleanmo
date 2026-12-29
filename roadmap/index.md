---
title: "Gleanmo Roadmap"
goal: "Get off Neon/Hikari pain and Airtable dependency while keeping Gleanmo fast, reliable, and fully owned."
---

# Roadmap

## Current Focus

- [017-infrastructure.md](./017-infrastructure.md) - Database migration from Neon to DigitalOcean (now the top priority — see note below)
- [014-data-migration-status.md](./014-data-migration-status.md) - Airtable retirement and non-Airtable source tracking
- [063-qol-quick-actions.md](./063-qol-quick-actions.md) - Navigation & logging QOL (analytics-backed; items 1–4 implemented, home strip needs reconciliation)
- [039-local-dev-db-locking.md](./039-local-dev-db-locking.md) - RocksDB file lock prevents running REPL and CLI migrations concurrently
- [078-data-export.md](./078-data-export.md) - One `/app/export` page: generic per-entity exports plus named composite exports, feeding the health-coach agent by copy-paste (interim to 061-ai-assistance.md)
- [075-exercise-export.md](./075-exercise-export.md) - Build the exercise export assembler (sessions → sets → lines). Page registration depends on 078.
- [061-ai-assistance.md](./061-ai-assistance.md) - Scoped API v1 and agent discovery are implemented. The task adoption check remains open.

## Prioritization Lens

Immediate work should remove infrastructure friction or reduce dependency on Airtable as a system of record. Prioritize in this order:

1. Move production database hosting off Neon and stabilize connection behavior.
2. Archive the final Airtable export and retire the base.
3. Fix local migration workflow friction that slows data-porting work.
4. Preserve lineage and cleanup metadata only where it helps migration confidence.
5. Resume product polish after the database and Airtable exit paths are complete.

**Airtable exit complete (2026-07-31).** m003–m006 all ran against production
on same-day exports: 1,132 symptom-logs, 24 mood-logs, 277 boulder-problems /
84 sessions / 676 attempts, and 471 exercises / 2,563 sessions / 10,190 sets +
lines. No Airtable-backed dataset remains — see
[014-data-migration-status.md](./014-data-migration-status.md). Remaining exit work is
retirement housekeeping: a final archive export and shutting the base down.
With imports complete, priority 1 (Neon → DigitalOcean,
[017-infrastructure.md](./017-infrastructure.md)) is now the top of the list, and the
remaining home quick-actions work are no longer competing with a migration.

## Secondary Focus

- [021-performance.md](./021-performance.md) - Performance monitoring and profiling dashboard
- [013-dashboard-performance.md](./013-dashboard-performance.md) - Home page dashboard performance improvements
- [105-slow-content-after-shell.md](./105-slow-content-after-shell.md) - The regions behind the fast shells still take 1–5s; attribute, rank, and fix them
- [012-daily-focus.md](./012-daily-focus.md) - Existing daily task workflow; evaluate a manageable chosen list after conversational cleanup
- [010-calendar.md](./010-calendar.md) - Year-at-a-glance calendar with event interactions and external sync
- [008-backlog.md](./008-backlog.md) - Minor improvements without full work-unit docs

## Task Product Sequence (2026-09-07)

Task use stopped after the backlog became overwhelming.
Within task work, prioritize renewed use before expanding organization features.
This sequence does not reorder the infrastructure priorities above.

1. Use the scoped agent API for conversational cleanup, next-action selection, and approved batch updates in [061-ai-assistance.md](./061-ai-assistance.md).
2. Evaluate one week of normal use for voluntary return, useful task choices, and reduced review effort.
3. Address observed daily friction through [012-daily-focus.md](./012-daily-focus.md), including a proposed review of automatic carry-forward; the direction for today is now [094-today-plan.md](./094-today-plan.md).
4. Add [inbox quick capture](./093-inbox-quick-capture.md) so Reminders stops being a capture queue. Decided 2026-10-05: build it offline-first from the start, since a cached page also opens instantly.
5. Replace Reminders' scheduled alerts in three milestones ([086-recurring-tasks.md](./086-recurring-tasks.md#reminder-milestones-2026-10-05)): in-app date reminders on today, then recurrence, then push. Geofences are on hold because a PWA cannot geofence.

Defer Things-style tags, project headings, and additional statistics until use establishes their value. Recurrence is now step 5's second milestone.
Existing task polish drafts remain candidates; they do not precede the adoption check unless a defect blocks that trial.
PWA notification scaffolding does not establish working reminder delivery.

## Work Units

### Active

- [048-inline-entity-creation.md](./048-inline-entity-creation.md) - Phases 1–2 shipped; workout screen fixes 2026-12-28. See the work unit for later phases.
- [109-spacedash-screen-iterations.md](./109-spacedash-screen-iterations.md) - Every screen in priority order: the Spacedash v1 first pass, then the user's in-depth re-evaluation of each screen (child of 087)

- [105-slow-content-after-shell.md](./105-slow-content-after-shell.md) - Workout requests improved to 13–571ms on 2026-11-05. Production baseline recorded 2026-11-11 (goal suggestion 11.98s, goal detail 3.84s mean, goals list 6.12s max, home timeline 1.51s). On 2026-11-18, step 0 added deferred-region and source spans, and goal-source reads ran ~4x faster on a copy of local dev data. On 2026-12-02, binding task type and owner reduced the synthetic `/app/timeline` task scan from 547–565ms to 40–47ms median with matching results. The union-of-range-scans proposal remains a separate selection decision.
- [097-cronometer-recipe-export.md](./097-cronometer-recipe-export.md) - Standalone custom recipe JSON and ingredient CSV export; live catalog discovery requires a user-run check.
- [099-security-audit.md](./099-security-audit.md) - Fixes shipped. User closeout and optional follow-up decisions remain.
- [056-cronometer-integration.md](./056-cronometer-integration.md) - Food, recipes, biometrics and daily summaries from Cronometer for the agent API; slices A–C built and tested 2026-10-12 (sync, encrypted per-user credentials, read-only API groups, `/app/cronometer`), plus a dev-only fake API for local and CI sync; activity observations readable via a read-only Activities API group (2026-10-13); live sync, CSV backfill, and configurable scheduled sync pending
- [061-ai-assistance.md](./061-ai-assistance.md) - Agent API v1 built 2026-10-08: scoped bearer tokens, permission-checked reads, one checked all-or-nothing `tx` write endpoint with dry run; agent discovery built 2026-10-20 (`/agents` guide + `/llms.txt`, Agent Skill, generated OpenAPI, api-catalog, token-page setup prompt; MCP deferred); 2026-10-13 note pending: per-document writes to generic imported entities (food logs, biometrics, activities)
  Follow-up requested 2026-10-18: edit existing API token permissions without replacing the token.
  Evaluate an in-repo Rust CLI with downloadable binaries, token-authenticated JSON commands, MCP mode, and auditable calls as part of standardized agent discovery.
  Add a super-user-only, read-only Performance monitoring permission to API tokens.
  Agent read ergonomics recorded 2026-11-04: relation filters in the scan, parent-time windows, nested exercise reads shared with 075, and an optional change feed.
  Investigate reported same-batch project/goal reference rejection after a successful dry run; align validation and document the two-batch workaround (2026-10-18).
  AI-created attribute on entities recorded 2026-11-09: mark agent-created records so the user can see, filter, and review them; open questions only.
- [017-infrastructure.md](./017-infrastructure.md) - Database migration from Neon to DigitalOcean
- [014-data-migration-status.md](./014-data-migration-status.md) - Airtable retirement and non-Airtable source tracking
- [015-exercise.md](./015-exercise.md) - Exercise tracking with superset support; notes on sets and lines re-requested 2026-10-04; browse definitions by body part, isometric work, loading, and equipment alongside label search; to consider: a menu entry straight to the active workout session, or one that starts one (2026-11-09); quick edit of timer start and end times, sets first, other timers later (2026-11-11, open questions only)
- [021-performance.md](./021-performance.md) - Performance monitoring dashboard; quick copy of the visible report; research questions and sources for single-core server lessons from Arjay McCandless's videos (2026-11-09, not started)
- [013-dashboard-performance.md](./013-dashboard-performance.md) - Home page dashboard performance improvements
- [098-perceived-performance.md](./098-perceived-performance.md) - Slow pages render a fast shell with shaped skeletons, then fill from the same URL's `?full=1` page in one or a few htmx requests; deployed, shells confirmed fast in prod 2026-10-25; open questions and region-id tests left
- [012-daily-focus.md](./012-daily-focus.md) - Existing daily task workflow; further changes depend on the AI-assisted adoption check
- [010-calendar.md](./010-calendar.md) - Year-at-a-glance calendar with event interactions and external sync; moon-phase notifications and correlation of entities with moon phases, seasons, and solar events recorded 2026-11-09
- [008-backlog.md](./008-backlog.md) - Minor improvements without full work-unit docs
- [025-reading-tracker.md](./025-reading-tracker.md) - Lightweight Goodreads replacement with timer-backed sessions
- [024-reading-schema-proposal.md](./024-reading-schema-proposal.md) - Draft Malli schemas for reading entities
- [066-unified-timer-page.md](./066-unified-timer-page.md) - One timer workspace: all running timers, search-to-start, one-tap start/stop without form bounces (implemented 2026-07-27; e2e/screenshot validation pending)
- [071-timer-running-flag.md](./071-timer-running-flag.md) - Replace the two-full-scan set difference behind active timers with an indexed flag derived at write time, reconciled daily (built and tested 2026-08-04; deploy + m007 backfill, prod confirmation pending)
- [081-goals-dashboard.md](./081-goals-dashboard.md) - Core dashboard and review fixes implemented; sampled user testing reported working.
  Dogfood 2026-10-04: rename "completed days" to "elapsed days" across UI, docs, and code; mobile usability; log from a goal's view.
  Activity keyboard navigation and per-row editing are implemented.
  Synthetic query profiling is complete; ten-year windows need a performance follow-up.
  Full E2E remains before shipping; historical comparisons remain a feature follow-up.

- [089-goal-target-suggestion.md](./089-goal-target-suggestion.md) - Goal editor suggests a slight-stretch target from the user's own history (built and tested 2026-09-22; user check pending)
- [090-goal-live-today.md](./090-goal-live-today.md) - Live today values on goals beside the completed-day baseline, projections at the live average and the last 14 days' pace; weekly goals drop pace and projection (built and tested 2026-09-25; user check 2026-10-04: "Needed today" went unnoticed — needs prominence; 2026-10-05: card text cluttered, wants a catch-up amount and nearer thresholds; ruler page 2026-10-06; list rows and goal page show today's hold-steady and even-pace needs 2026-10-26, user check pending)
- [091-pinned-goals.md](./091-pinned-goals.md) - Pinned goals lead the goals page and show as compact cards on the home screen (built and tested 2026-09-25; latency with several real pins and user check pending; met-pace home chips intent recorded 2026-10-04, mockups first)

### Ready

- [108-time-align.md](./108-time-align.md) - Daily planning on `/app/plan`: `plan-item` (anchored window, flexible budget, or sometime today) compared at read time against activity logs on a sleep-compressed timeline; v0 target 2026-11-22
- [075-exercise-export.md](./075-exercise-export.md) - The exercise composite export (session → set → line as nested Markdown or JSON, denormalized to CSV); depends on 078-data-export.md
- [074-query-shape-audit.md](./074-query-shape-audit.md) - Find clauses that cost without narrowing, and ranges that never prune, across db/queries.clj
- [063-qol-quick-actions.md](./063-qol-quick-actions.md) - Navigation & logging QOL: sidebar reorder, stop-in-place timers, boulder problem discoverability, home quick actions
- [059-heatmap-performance.md](./059-heatmap-performance.md) - Heatmap viz page perf via year-bounded projection scans, shared rel-cache, parallel lazy-loaded year cards
- [027-screenshot-runner.md](./027-screenshot-runner.md) - Manifest-driven series capture for the visual timeline (manifest + runner + agent policy shipped; Biff-task glue + CI archive pending)
- [069-crud-relation-select-scale.md](./069-crud-relation-select-scale.md) - Relationship selects render every related entity; ~10k options froze the exercise-line edit form on mobile
- [079-htmx-navigation-consistency.md](./079-htmx-navigation-consistency.md) - One navigation model: boost all 42 native form POSTs through htmx, delete the hand-rolled double-submit guard in favor of hx-sync, drop the two unused vendor scripts; start buttons need unmistakable in-flight feedback (dogfood 2026-10-04)

### Draft

- [114-dev-session-isolation.md](./114-dev-session-isolation.md) - Keep a separate login per local dev server in one browser; servers on different ports currently share one session cookie
- [113-memento-mori-calendar.md](./113-memento-mori-calendar.md) - Experimental life-in-weeks page (`/app/calendar/life`): 100×52 week grid from `user/birth-date`, with a proposed `life-event` schema (milestones by `day`, periods by `beginning`/`end`) drawn as colored spans and markers; draft built in a worktree for review
- [112-soft-event-times.md](./112-soft-event-times.md) - Calendar events whose beginning and end each carry a range of possible times until the user sets the actual times after the event; schema, visualization, and iCal mapping to be designed
- [111-spacedash-accessible-coloring.md](./111-spacedash-accessible-coloring.md) - Colorblind-safe palette preset(s), optional high-contrast / OS contrast support, and WCAG contrast verification for Spacedash v1
- [110-appearance-on-user.md](./110-appearance-on-user.md) - Store appearance (mode, palette, frame) on the user record so it follows the account across devices and the iOS PWA/Safari storage split; optional per-device override is an open question
- [107-api-exercise-line-list-500.md](./107-api-exercise-line-list-500.md) - `GET /api/v1/entities/exercise-line` returns 500 at every offset (including 0) after one successful first page on 2026-11-13; other types paginate fine
- [106-standard-script-names.md](./106-standard-script-names.md) - Migrate callers to standard commands after the initial compatibility aliases; preserve existing workflows.

- [104-recorded-time-zone.md](./104-recorded-time-zone.md) - Every entity with a timestamp or interval stores the zone it was recorded in (12 lack it), defaulted from the user setting and used to both parse and render its instants; m008 backfill, converter fix, and an enforcing registry test
- [103-relation-ownership-checks.md](./103-relation-ownership-checks.md) - Accept a related-record id on write only when it belongs to the same user (CRUD relations, timer parent/location, bouldering problem, workout exercise)
- [102-content-security-policy.md](./102-content-security-policy.md) - Enforced CSP as a backstop for missed escaping, after moving inline scripts and handlers into served files
- [096-go-port-experiment.md](./096-go-port-experiment.md) - Record of a time-boxed AI port to Go + SQL (2026-10-07): impressions, and the preconditions (acceptance suite, vanilla CSS, Go vs Rust, data migration) for a real rewrite plan
- [095-generic-entity-statistics.md](./095-generic-entity-statistics.md) - Generic cumulative and frequency charts; mean, median, mode, min, and max for meaningful measures and occurrence counts

- [094-today-plan.md](./094-today-plan.md) - Today as one short daily plan: chosen tasks, habit/goal targets, and lightweight day items that inflate neither tasks nor habits; mockups first
- [093-inbox-quick-capture.md](./093-inbox-quick-capture.md) - An offline-first capture page that opens instantly from the device cache and syncs tasks into the inbox, so Reminders stops being a capture queue
- [092-goal-comparisons-records.md](./092-goal-comparisons-records.md) - Compare a goal with last week and last year, show best and worst periods of all time, and count weekly streaks; blocked on how history coverage is established
- [088-timer-cross-device-staleness.md](./088-timer-cross-device-staleness.md) - A running timer on the home page keeps ticking after it is stopped on another device; pick a pushed invalidation or a long-interval poll
- [084-symptom-blood-glucose.md](./084-symptom-blood-glucose.md) - Record blood glucose alongside the other vitals on symptom-log, and allow a vitals-only log
- [087-essential-information-redesign.md](./087-essential-information-redesign.md) - Establish a general style, then iterate through every screen for essential content and attention hierarchy; [running screen inventory](./screen-inventory.md); umbrella for 038, 040, and CRUD redesign
- [086-recurring-tasks.md](./086-recurring-tasks.md) - Tasks that repeat on a schedule, plus the reminder plan: in-app date reminders, then recurrence, then push
- [085-dream-log.md](./085-dream-log.md) - A dream-log entity, so dreams can later be mined for recurring themes
- [082-exercise-effort.md](./082-exercise-effort.md) - Record on each exercise line whether a set reached failure or how many reps were left
- [078-data-export.md](./078-data-export.md) - Export page, generic per-entity exporter, and the composite registry, in Markdown/CSV/JSON; interim to the full ai-assistance API/CLI/MCP
- [076-performance-regression-tracking.md](./076-performance-regression-tracking.md) - Make performance comparable across deploys — scheduled snapshots, cross-instance aggregation, per-SHA grouping, and a synthetic benchmark so low traffic still yields data
- [077-scheduled-work-multi-instance.md](./077-scheduled-work-multi-instance.md) - Multiple backend instances: the list of everything that assumes one container — scheduled work, tx listeners, queues, performance metrics saving, Cronometer session tokens
- [070-screenshot-series-heartbeat.md](./070-screenshot-series-heartbeat.md) - Capture the visual timeline in CI against a fixed fixture, published to an orphan branch
- [020-mood.md](./020-mood.md) - Structured mood logging with Airtable backfill; experience sampling ideas (post-timer check-ins, random push pings, custom short experiments, and a 10-second check-in screen) recorded 2026-12-14
- [009-bouldering.md](./009-bouldering.md) - Climbing sessions and problem attempts; screen is built — gym-use feedback 2026-10-04: stop/resume and discard a running attempt, visual identity distinct from workout
- [039-local-dev-db-locking.md](./039-local-dev-db-locking.md) - RocksDB file lock prevents running REPL and CLI migrations concurrently
- [049-schema-consistency.md](./049-schema-consistency.md) - Audit and standardize all Malli schemas for naming, field ordering, and conventions
- [042-entity-merge.md](./042-entity-merge.md) - Merge duplicates such as pullp into pullup; discover and repoint all workout and goal references automatically
- [072-exercise-session-location-relation.md](./072-exercise-session-location-relation.md) - Replace the free-text location string on exercise-session with a proper location relation, matching every other log entity
- [037-biff-upgrade-v1-9.md](./037-biff-upgrade-v1-9.md) - Upgrade Biff and task libs to at least v1.9.0, then validate XTDB/Agrona changes and Java 25 compatibility
- [031-dynamic-server-port.md](./031-dynamic-server-port.md) - Make the server dynamically choose a port to run on to support git worktree and multiple project development
- [016-generic-viz.md](./016-generic-viz.md) - Generic visualizations for timestamp/interval entities
- [029-search-filter.md](./029-search-filter.md) - Search entity labels across full lists, so existing exercises can be found before creating duplicates
- [036-timer-overlap-metrics.md](./036-timer-overlap-metrics.md) - Show overlap-aware daily and per-project timer metrics with clear unique vs. raw totals
- [052-activity-timeline.md](./052-activity-timeline.md) - Chronological timeline view with day separation and quick edit access
- [073-home-timeline-interval-times.md](./073-home-timeline-interval-times.md) - Render an interval's stop time alongside its start time in the home activity timeline, so a row shows its full span
- [032-task-activity-logs.md](./032-task-activity-logs.md) - Spawn time logs from tasks and link habits/calendar events to tasks
- [035-workflow-optimization.md](./035-workflow-optimization.md) - Dashboard quick reference, minimize clicks for logging, and a stats page (generic min/max/median/mean/quartiles/pace, computed on request)
- [054-bm-log-bloating.md](./054-bm-log-bloating.md) - Add bloating tracking to bm-log schema with flexible modeling options
- [050-config-cleanup.md](./050-config-cleanup.md) - Audit and consolidate configuration files to remove legacy artifacts
- [060-keyboard-navigation.md](./060-keyboard-navigation.md) - Audit of keyboard accessibility across forms and index views, with phased remediation roadmap
- [044-form-tab-ordering.md](./044-form-tab-ordering.md) - Ensure logical tab order across all CRUD forms for keyboard accessibility (superseded by 060-keyboard-navigation.md)
- [045-redirect-audit.md](./045-redirect-audit.md) - Audit all actions to implement intuitive redirects with query parameter support
- [023-reading-airtable-spec.md](./023-reading-airtable-spec.md) - Airtable schema reference for reading migration
- [026-roam-integration.md](./026-roam-integration.md) - Project timers shipped; Roam metrics integration pending
- [034-today-reorder-performance.md](./034-today-reorder-performance.md) - Fix slow response when reordering items on the today page
- [043-pwa-experience.md](./043-pwa-experience.md) - Verify PWA scaffolding; show paths and offer copy-link / open-in-browser in standalone mode; push delivery requirements for reminders (offline capture moved to 093)
- [064-timer-dashboard-inline-create.md](./064-timer-dashboard-inline-create.md) - True inline parent creation on timer dashboards (follow-up to 048-inline-entity-creation.md)
- [041-ui-juice.md](./041-ui-juice.md) - Micro-interactions, animations, and haptic feedback for delight
- [067-global-action-modal.md](./067-global-action-modal.md) - One shared HTMX modal shell for confirm-and-act prompts, replacing per-page overlays, inline prompt slots, and the native `confirm()` on CRUD deletes
- [022-plausible-user-identification.md](./022-plausible-user-identification.md) - Add user identifiers to Plausible analytics to distinguish individuals
- [018-life-chart.md](./018-life-chart.md) - Lifetime view with years as rows and weeks as cells
- [019-memento-mori.md](./019-memento-mori.md) - Finite-time visualization anchored to calendar data
- [011-cognitive-games.md](./011-cognitive-games.md) - Cognitive games to track performance trends
- [028-screenshots.md](./028-screenshots.md) - Visual changelog via periodic route screenshots
- [030-drawing-practice.md](./030-drawing-practice.md) - Timed drawing session habit with tracking and motivation tools
- [033-today-navigation.md](./033-today-navigation.md) - Page through dates on today view and richer focus date filtering
- [058-task-focus-last-edited-filter.md](./058-task-focus-last-edited-filter.md) - Add sort and filter controls for last-edited tasks on the focus page
- [038-today-mobile-redesign.md](./038-today-mobile-redesign.md) - Redesign the today task page for better mobile ergonomics and responsiveness
- [040-today-ux-polish.md](./040-today-ux-polish.md) - Improve task completion feedback, add project selection to quick-add, and default the other fields so a quick-added task feels complete
- [046-exercise-insights.md](./046-exercise-insights.md) - Visual daily exercise summary with muscle heatmap and session stats
- [080-relation-defaults.md](./080-relation-defaults.md) - Curated per-relation defaults that prefill log fields from the related entity (meditation position first; medication dose, book format, exercise unit to follow)

### Dropped

- [055-reading-log-pages.md](./archived/055-reading-log-pages.md) - Superseded by the reading-position and goals implementation plan in 081

### Done

- [100-agent-api-security.md](./100-agent-api-security.md) - Agent API security review (2026-10-18): every area given a verdict with a test; fixed pre-auth body size, malformed-body 500s, response caching, profiler key growth, and relations to hidden parents, plus token expiry and a site-wide body cap; reached `main` 2026-10-25, closed 2026-12-13
- [083-lucide-icon-consolidation.md](./archived/083-lucide-icon-consolidation.md) - Shared Lucide icon system shipped.

- [051-email-auth.md](./archived/051-email-auth.md) - Passwordless email sign-in — magic links and 6-digit codes — through MailerSend under reCAPTCHA; shipped 2026-07-04
- [068-labeled-rating-scales.md](./archived/068-labeled-rating-scales.md) - Store ratings as numbers, pick them by label (`:crud/scale`); shipped 2026-07-31 ahead of the m003/m006 prod imports
- [065-navigation-redesign.md](./archived/065-navigation-redesign.md) - Layered navigation, shared page shell across every page, and the mobile tab bar (absorbed 062-mobile-tab-bar.md)
- [062-mobile-tab-bar.md](./archived/062-mobile-tab-bar.md) - Absorbed into 065-navigation-redesign.md
- [053-airtable-metadata-consistency.md](./archived/053-airtable-metadata-consistency.md) - Settled: the four deployed entities need no action
- [057-auth-expired-home-layout.md](./archived/057-auth-expired-home-layout.md) - Fix home page showing login form inside authenticated layout when session expires
- [047-timer-stale-start-time.md](./archived/047-timer-stale-start-time.md) - Fix timer starting with old timestamp when PWA has been idle on timers page

### Archived

- [archived/002-medication.md](./archived/002-medication.md) - Medication logging with Airtable history import
- [archived/003-pain.md](./archived/003-pain.md) - Pain logs (unified into symptom schema 2026-02-21)
- [archived/005-query-optimization.md](./archived/005-query-optimization.md) - Batched related entity lookups - 93% query reduction
- [archived/006-rewrite-analysis.md](./archived/006-rewrite-analysis.md) - Language/stack evaluation (deferred - staying with Clojure)
- [archived/004-postgres-migration.md](./archived/004-postgres-migration.md) - Historical Postgres migration decision log
- [archived/001-backlog-2025-10-31.md](./archived/001-backlog-2025-10-31.md) - Archived backlog snapshot
- [archived/007-task-management.md](./archived/007-task-management.md) - Task system with behavioral signals and actionable lists

## Quick Ideas

- [Task planning ideas](./008-backlog.md#task-planning-ideas-2026-10-18): optional task estimates and additional task views, including Kanban and calendar.
- See [008-backlog.md](./008-backlog.md) for minor improvements not promoted to standalone work units yet
- Check that form edit detection works. Source: notebook, `personal-console/`, 2026-11-25.
- Goal type for an activity done daily but intermittently: more engaging than a cumulative goal that is always behind. Source: notebook, `personal-console/`, 2026-12-07.
