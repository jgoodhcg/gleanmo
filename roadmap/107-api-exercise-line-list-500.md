---
title: "API exercise-line List Returns 500"
status: draft
description: "GET /api/v1/entities/exercise-line returns 500 Internal error at every offset, including 0, after one successful first page; other types paginate fine"
created: 2026-11-13
updated: 2026-11-13
tags: [api, bug, exercise, performance]
priority: high
---

# API exercise-line List Returns 500

## Intent

An agent reading workout history through the API cannot list
`exercise-line` at all. Every other type it tried pages through without
trouble, so exercise lines are the one gap in an otherwise complete export.
Find the cause and make the list endpoint work for this type at every page.

## Specification

Observed 2026-11-13 against production:

- `GET /api/v1/entities/exercise-line` returns HTTP 500 with
  `{"error":"Internal error."}` at offset 0, for both `limit=100` and
  `limit=500`.
- The first request that day (`limit=500`, `offset=0`) succeeded **once**.
  The next request, and every one after, returned 500 — offsets 0, 500,
  1000, and 1500.
- `exercise-set`, `exercise`, `goal`, and `project-log` paginate fine with
  the same token.

After this work:

- Listing `exercise-line` returns 200 at every offset up to the end of the
  user's history, at `limit` values up to the max (500).
- The cause is identified and recorded below, not just worked around.

## Validation

- [ ] Root cause recorded in Notes, with the stack trace from the prod log
      (`doctl apps logs <app-id> --type run`, search "API request failed")
- [ ] A test in the API test namespace reproduces the failure before the fix
      and passes after it
- [ ] Paging all of `exercise-line` in prod returns 200 for every page
- [ ] `just validate`

## Scope

- Only the list endpoint for `exercise-line`, plus any shared cause that
  turns out to affect other types.
- Not a redesign of API pagination (offset vs cursor) unless the cause
  requires it.

## Context

- Handler: `list-handler` in `src/tech/jgood/gleanmo/api.clj`; errors are
  swallowed into the generic 500 by `wrap-json-errors`, which logs the
  exception — the real cause is in the prod log.
- Read path: `queries/all-entities-for-user` (`db/queries.clj`), then
  `coerce/doc->json` (`api/coerce.clj`) per item.
- Schema: `exercise-line` in `src/tech/jgood/gleanmo/schema/exercise_schema.clj`.
- `exercise-line` is by far the largest exercise type (~10k+ rows; see
  `069-crud-relation-select-scale.md`), so a cost that is fine for sets may
  not be fine here.

## Open Questions (draft only)

- What does the logged exception say? That decides everything below.
- Why did offset 0 succeed once and then fail? Candidates to rule in or out
  with the log: a timeout or memory limit hit only after the first request
  warmed or filled something; a document written between the two requests
  that `doc->json` cannot encode; a sensitive/archived/parent-visibility
  filter that throws on some line.
- Does the failure depend on `limit`, or would `limit=1` also fail?

## Notes

- 2026-11-13: reported from an agent API export session; captured verbatim
  in Specification above.
