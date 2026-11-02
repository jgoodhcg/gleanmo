---
title: "Migrate callers to standard script names"
status: draft
description: "Migrate Gleanmo documentation and automation to standard entrypoints while preserving existing commands during transition."
created: 2026-11-02
updated: 2026-11-02
tags: [developer-experience, tooling, blueprint]
priority: low
---

# Migrate Callers to Standard Script Names

## Intent

Make Gleanmo's development commands consistent with the blueprint without breaking existing workflows.
The initial rollout adds `just dev`, `just build`, and `just start` as compatible entrypoints.
Existing `just lint` and `just test` already use standard names.

## Specification

- Inventory command references in documentation, agent policy, CI, Docker, scripts, and Biff tasks.
- Map each reserved operation to one canonical command under `[BP-ENV-SCRIPTS]`.
- Prefer the standard names in new documentation; preserve existing commands during migration.
- Validate argument forwarding, environment handling, exit status, and artifact paths for each migrated caller.
- Preserve `lint-fast`, formatting checks, and E2E commands where they represent distinct operations.
- Preserve the user-run server rule and the existing production deployment boundary.
- Record remaining compatibility commands and the agreed retirement policy in `AGENTS.md`.
- Remove an existing command only after separate user approval and verified caller migration.

## Validation

- [ ] `just --list` and `just --dry-run dev build start lint test` resolve the expected commands.
- [ ] Compare original and new commands for argument, environment, exit-status, and artifact behavior.
- [ ] Run `just validate` after changes to executable task code.
- [ ] Build the jar through the canonical build command in an authorized environment.
- [ ] With user approval, verify runtime startup against isolated local fixtures.
- [ ] Check Docker and CI configuration without deploying or accessing production.
- [ ] Search tracked files for remaining legacy callers and explain deliberate exceptions.
- [ ] Run the canonical blueprint structural checker and `git diff --check`.

## Scope

This unit covers command naming and caller migration only.
It excludes dependency changes, database migrations, production access, deployment changes, and product behavior.
The initial alias rollout does not change Docker, CI, or Biff internals.

## Context

- User direction, 2026-11-02: add light aliases first; avoid breaking existing commands; roadmap the full Gleanmo migration.
- `../Justfile` — standard entrypoints and existing validation recipes.
- `../AGENTS.md` — compatibility deviations and user-run server policy.
- `../AGENT_BLUEPRINT.md` `[BP-ENV-SCRIPTS]` — reserved script meanings.
- `../dev/tasks.clj` and `../deps.edn` — existing Biff tasks and CLI entrypoint.
- `../Dockerfile` — current production build and jar runtime.

## Open Questions

- Which legacy entrypoints must remain permanently supported?
- What evidence and deprecation period are required before removing an alias?
