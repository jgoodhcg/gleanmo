---
title: "Performance Monitoring Requirements"
status: active
description: "Performance monitoring and profiling dashboard"
tags: []
priority: medium
created: 2026-02-02
updated: 2026-11-09
---

# Performance Monitoring Requirements

## Work Unit Summary
- Problem / intent: Make performance regressions visible and target known slow paths, starting with habit-related queries.
- Constraints: Avoid noisy logs, keep the dashboard light, and rely on XTDB history for time series.
- Proposed approach: Keep Tufte snapshots and extend with charting and targeted query optimizations.
- Open questions: What is the simplest path to reduce habit label queries from O(n) to O(1)?

## Goals
- Capture per-request and database-layer latencies without printing noisy console logs.
- Persist periodic summaries so historical metrics are queryable via XTDB entity history.
- Surface metrics through an in-app dashboard instead of raw log output.
- Provide concrete visibility into known slow paths, starting with the habit-log visualization queries.

## Architecture Sketch
- Initialize Tufte once at system startup; wrap HTTP handlers and DB helpers with profiling blocks.
- Schedule a Chime task that flushes aggregated metrics into a single `:performance-report` document; rely on XTDB immutability for time-series history.
- Provide a `/app/metrics/performance` route that reads the document’s history and renders charts using the existing viz UI helpers.
- Store the latest snapshot for each node under `:performance-report/global`; rely on XTDB history for time-series data rather than accumulating vectors in the document.

## ✅ Implementation Update (2025-10-23)
- **Request profiling middleware** is active app-wide via `obs/wrap-request-profiling`, so every Ring request records timing data into Tufte’s accumulator.
- ~~**Background snapshots** run every 60 seconds, flushing the accumulator into `:performance-report` XTDB documents that capture instance metadata, git SHA, and per-route aggregates.~~
  **No longer true (corrected 2026-08-03).** There is no scheduled snapshot
  task. `worker.clj`'s only `:tasks` entry is `print-usage` every 5 minutes,
  and `obs/persist-instance-snapshot!` has exactly one caller —
  `app.clj:384`, the "Persist & Reset Metrics" button on the monitoring page.
  Snapshots are **manual**.

  Worth knowing when reading the dashboard: "TOTAL SNAPSHOTS" counts button
  presses, not elapsed minutes, and the live metrics panel covers only the
  window since the last press. Neither tells you how long the instance has
  been up, so neither tells you whether a slow number is a cold cache or the
  steady state. To compare a deploy: press persist right after it comes up,
  then again once it has been exercised.
- **Super-user dashboard** now lives at `/app/monitoring/performance`, offering rolling windows, snapshot counts, and human-readable summaries for each profiled route.
- **Planned follow-ups**: Chart visualizations of the history are still a future enhancement—current UI is textual but the storage model is in place.
- **Cross-instance aggregation is now its own work unit**: [076-performance-regression-tracking.md](./076-performance-regression-tracking.md), which also covers the scheduled flush this document once claimed had shipped, grouping by git SHA rather than by instance, and a synthetic benchmark so a quiet week still produces comparable data.

## Quick Copy of Monitoring Logs (2026-10-18)

Add a Copy action to `/app/monitoring/performance` for the visible monitoring report.
Copy the current live metrics and any displayed persisted snapshots as readable plain text, including the capture time, instance, git SHA, route, and latency summaries where available.
Keep the copied content aligned with the selected view so it can be pasted into an issue or an agent conversation without manual selection.
Show a brief success or failure message after the copy attempt.
Confirm the exact text layout when implementing the action.

## Research: single-core server lessons (2026-11-09) — not started

Inbox item from triage in `personal-console`.
Record of the questions and sources only; the research is not done.

Arjay McCandless publishes videos that load-test web stacks on a small DigitalOcean server ("max out a cheap server").
Gleanmo runs as one App Platform container with 1 GB RAM and 1 shared vCPU ([077](./077-scheduled-work-multi-instance.md)), on the JVM with XTDB 1.x over PostgreSQL.
The goal is to find which of his lessons apply to that box.

### Sources

- "Max out a cheap server" video: <https://www.youtube.com/watch?v=TbsynnWC6BA> (not yet reviewed).
- "Which Programming Language Can Handle the Most Users on a $12 Server?" <https://www.youtube.com/watch?v=sQXFhh_PiG4>
- "I Asked Expert Programmers to Max Out a $12 Server" <https://www.youtube.com/watch?v=QGWKCaglSBI>
- Challenge rules: <https://github.com/arjaythedev/twelve-dollar-server-challenge>
- Existing summary of the two videos above: `~/projects/agent-blueprint/skills/choosing-app-stack/references/twelve-dollar-server-evidence.md` (outside this repo; read-only).
  It records a 1 vCPU / 2 GB droplet, a Spring Boot JVM at about 600 MB, and PostgreSQL CPU as the first limit for the fast stacks.
- To do during research: search for other relevant videos from the same creator and list them here.

### Questions

- [ ] Which lessons transfer to a 1 GB container, when the videos used 2 GB?
      What heap, metaspace, and direct memory does the app use in prod now?
- [ ] JVM flags: the `Dockerfile` `CMD` sets no heap size or GC.
      Does container-aware ergonomics pick a good heap and collector for 1 GB and 1 shared vCPU (Serial GC is the default under 2 CPUs)?
- [ ] Thread counts: how many Jetty, XTDB, Chime, and Hikari threads run on one core, and do they contend?
- [ ] Connection pool: `:biff.xtdb.jdbc-pool/maximumPoolSize` is 5 in prod (`resources/config.edn:22`), set for Neon.
      The videos found pool size and timeouts limited throughput before the language did.
      What size fits one core after the move off Neon ([017](./017-infrastructure.md))?
- [ ] Database process: the videos found that a separate database process was the first limit on one host.
      XTDB 1.x keeps its index in local RocksDB and the document and transaction logs in PostgreSQL.
      Where does a request spend CPU: app, RocksDB, or the network to PostgreSQL?
- [ ] Request shape: the shells and `?full=1` fills ([098](./098-perceived-performance.md), [105](./105-slow-content-after-shell.md)) double the requests per page view.
      What does that cost on one core?
- [ ] Which "defaults cost more than languages" items exist here (driver settings, per-request work, logging, Tufte profiling overhead)?
- [ ] Which techniques from the optimized round apply without trading away safety or maintainability, and which do not apply to XTDB at all (for example, group commit)?
- [ ] How to measure: a synthetic load test against a local container limited to 1 CPU and 1 GB, compared through [076](./076-performance-regression-tracking.md)?
- [ ] Output: findings in this section, or a separate unit if the research produces a change plan.
