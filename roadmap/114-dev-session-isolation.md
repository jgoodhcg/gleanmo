---
title: "Separate Login Sessions per Local Dev Server"
status: draft
description: "Let one browser stay signed in to several local dev servers at once; today they share one session cookie, so signing in on one port replaces the login on the others"
created: 2026-12-28
updated: 2026-12-28
tags: [dev-experience, auth, worktrees]
priority: medium
---

# Separate Login Sessions per Local Dev Server

## Intent

Several checkouts can each run a dev server on their own port.
One browser must be able to hold a separate login for each of them.

User report (2026-12-28): "be able to separate logged in sessions within one browser and multiple dev servers running on the same machine [...] I recently ran into this and had to log out and login to test things."

## Specification

- In dev, each server uses a session cookie name that is unique to its port.
- Signing in or out on one port does not change the login on another port.
- Production keeps its current cookie name, so no user is signed out by the deploy.

## Validation

- [ ] Unit test: the dev cookie name includes the port, and the prod name is unchanged.
- [ ] Manual: run two servers, sign in to each as a different user in one browser window, then reload both.
- [ ] Manual: sign out of one server and confirm that the other stays signed in.
- [ ] `just validate` and `just e2e-test-all` pass.

## Scope

- Local dev only. Several accounts on one server is a separate feature.
- Shared dev databases are out of scope; each worktree keeps its own.

## Context

- Browsers do not separate cookies by port, so every `localhost:<port>` server reads and writes the same cookie.
- Biff's `wrap-session` (v1.8.27, `com.biffweb.impl.middleware`) sets no cookie name and has no option for one. Ring's default name applies everywhere.
- `src/tech/jgood/gleanmo/middleware.clj` `wrap-site-defaults` calls `biff/wrap-session`. This is the place to substitute a wrapper that passes `:cookie-name` to Ring.
- Worktree `config.env` files are copied from the main checkout and share its `COOKIE_SECRET`, so a server also accepts a login made on another port.
  The user ID in that login does not exist in the worktree's own database.
  Two worktree sessions attributed errors to this on 2026-12-28: "id: should be a uuid" on inline exercise create (8091), and a "Something went wrong" page (8092).
- A different `COOKIE_SECRET` per worktree stops the wrong-user login, but the ports still overwrite each other's cookie.
- Workaround until this ships: open the second server in a private window.

## Open Questions (draft only)

- Is a port-based name enough, or must two checkouts that reuse one port at different times also be separate?
- Must a session whose user is missing from the database redirect to sign-in instead of failing? This can be its own unit.
