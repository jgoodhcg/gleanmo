---
title: "Agent API security review (2026-10)"
status: done
description: "End-to-end review of the agent API and its tokens; eight fixes reached main 2026-10-25, every area given a verdict with a test"
created: 2026-10-18
updated: 2026-12-13
tags: [security, api, ai]
priority: high
---

# Agent API security review (2026-10)

## Questions for the user

None open. Answered 2026-10-19:

1. **Token expiry** (finding 6): add it.
   Done in `9eb3b51`: picked at creation, 90 days by default.
2. **Body limit on site routes** (finding 8): cap every route.
   Done in `6585a9e`.
   No site route takes uploads or JSON, so 1 MiB is ample.
3. **The 1 MiB cap** (finding 1): keep it for now.
   It is `middleware.body/max-bytes`.
4. **HTTPS at the edge**: checked against prod, see finding 15.

Closed 2026-12-13: the fix commits reached `main` in the 2026-10-25 push.

## Intent

The user wants confidence that the agent API is hardened:
token generation, storage, display, authentication, authorization,
and the `tx` write endpoint.
The audit in [099-security-audit.md](./099-security-audit.md) (originally `097-security-audit.md` on `security-audit`)
called token generation and hashing, group, sensitive and archived scoping,
and the `/tx` checks "sound".
This unit re-checks each of those claims with tests rather than taking them as given,
and covers the Cronometer and Activities groups added after that audit.

## Specification

Developed on branch `agent-api-security`, based on `dev` at `fafe84e`, and merged to `dev` and `main`.
One commit per finding, so each can be reverted alone.

| # | Finding | Severity | Decision | Commit |
|---|---------|----------|----------|--------|
| 1 | API routes decoded JSON and form bodies before the token check, with no size limit, so an unauthenticated client could make the server buffer and parse an arbitrarily large body | Medium | Fixed: bodies over 1 MiB get 413 (immediately when the declared length is too large, otherwise once the parser reads past the limit) | `82d0b61` |
| 2 | Malformed JSON escaped the API's JSON error handler (which sits inside the parser), so it came back as a 500 HTML page and logged an error-level stack trace. That log carried the decode error's ex-data, which holds the whole request, `Authorization` header included. No token was needed to cause this | Low–Medium | Fixed: JSON 400 | `4c64dc8` |
| 3 | API responses carried no `Cache-Control` | Low | Fixed: `no-store` on every API response, 401s included | `188ff21` |
| 4 | Request profiling keyed each request by its path, and only ids were normalized. The stats are cleared only when a super user persists a snapshot, so made-up paths (signed in or not, `/api` included) grew memory without bound | Low–Medium | Fixed: at most 1000 distinct keys per snapshot window; later new keys count as `:other` | `732cf99` |
| 5 | `tx` checked only that relation targets were owned by the user, not that the token could see them. A token without the sensitive/archived grant could move a record it sees under a sensitive or archived parent, which hides that record from the token. `flag-errors` refuses exactly this move when it's made with the record's own flag | Low | Fixed: targets must be visible to the token (`queries/visible-entity-ids`) | `522a6ff` |
| 6 | Tokens never expire | Low | Fixed: optional `api-token/expires-at` picked at creation (30 days, 90 days by default, 1 year, never); expired tokens get the revoked 401; `GET /types` reports `expires_at`. Additive: existing tokens have no expiry and keep working | `9eb3b51` |
| 7 | Request logs include the values of query parameters such as `q` and the equality filters (health search text) | Low | Fixed in [099-security-audit.md](./099-security-audit.md) (`1ef72cb` after rebase, merged to `main`), which keeps parameter names only | — |
| 8 | Site routes have the same unbounded body parsing as finding 1, before CSRF and sign-in checks | Low–Medium | Fixed: the cap moved into `wrap-base-defaults`, so it covers every route; site refusals are plain text, API refusals stay JSON | `6585a9e` |
| 9 | A create that names its own id returns "id is already in use" for an id held by any document in the database, whoever owns it | Info | Accepted: ids are random v4 UUIDs, so this check can't be used to find records; the check is what stops a create from overwriting someone's document | — |
| 10 | No rate limit on token authentication | Info | Accepted: tokens carry 256 random bits, so guessing is hopeless. An unauthenticated request costs one indexed lookup and, after finding 1, at most 1 MiB of body | — |
| 11 | `q` text search and large offsets read every document of a type for the token's user | Info | Accepted: needs a token, only touches the token owner's own data, and `limit` is capped at 500 | — |
| 12 | A relation may point at a visible record in a group the token can't read (e.g. a habits-only token setting a location id) | Info | Accepted: the record belongs to the same user, and reads already expose related ids as bare values by design (see `activities-group-test`) | — |
| 13 | After a token is created, browser Back can restore the revealed callout from the back/forward cache | Info | Accepted: this only happens on the user's own device. The page's HTML never contains the plaintext; only the `no-store` HTMX fragment does | — |
| 14 | Site routes had finding 2 too: malformed JSON on any site route was a 500, and the error log carried the request's headers, `Cookie` included. No sign-in was needed | Low–Medium | Fixed: plain-text 400 | `36c03e0` |
| 15 | Biff's `ssl-redirect` is off, so plain HTTP depends on the edge | Info | Verified on prod 2026-10-19: `http://` answers 301 to `https://` at Cloudflare, and HTTPS responses carry HSTS. A client set up with `http://` still sends its first request, header included, in cleartext before the redirect; only configuring `https://` avoids that | — |

### Verdicts by area

Tests are in `test/tech/jgood/gleanmo/test/api_security_test.clj` unless named otherwise.
Each one exercises a real XTDB node,
and the body tests go through `main/handler`, the handler Jetty calls.

| Area | Verdict | Evidence |
|------|---------|----------|
| Generation: `SecureRandom`, 32 bytes, base64url, `gmn_` prefix | Sound (agrees with 097) | `token-format-test`; `access/generate-token` |
| Storage: SHA-256 hex, no salt or pepper | Sound (agrees with 097). With 256 random bits of input, a salt or slow hash would add nothing. The stored hash isn't itself a credential | `token-format-test`, `bearer-parsing-test` |
| Lookup and comparison timing | Sound: the lookup is an indexed equality on the hash, so no attacker-controlled comparison happens in the app | `queries/api-token-by-hash` |
| Display prefix | Sound: 8 of the 43 random characters are stored, which leaves 208 bits unknown | `token-format-test` |
| One-time display | Sound: plaintext is sent once in a `no-store` HTMX fragment, never stored, never in a URL (no Referer or history leak), and the page makes no HTMX history snapshot (no `hx-push-url`) | `token-management-test`; `e2e/scripts/test-api-tokens.ts`; `.decisions/api-token-reveal.json` |
| Expiry | Finding 6 | `token-expiry-test` |
| Revocation | Sound: only the owner can revoke, and it takes effect on the next request | `token-management-test` |
| Listing, last-used | Sound: the list is a user-scoped query; `last-used-at` is advisory, updated at most every 5 minutes | `queries/api-tokens-for-user`, `api/touch-last-used!` |
| Per-user token limit | None; accepted for a single-user app | — |
| CSRF on token routes | Sound: `biff/form` token plus the site's anti-forgery middleware (covered site-wide by 097) | `app/api_tokens.clj` |
| Bearer parsing | Sound: only an exact `Bearer <token>` authenticates; Basic, empty, truncated, trailing data and the hash all fail | `bearer-parsing-test` |
| Missing, unknown, revoked, soft-deleted tokens | Sound: all get the same 401 | `authentication-test` (api_test), `bearer-parsing-test` |
| Session and CSRF bleed between site and API | Sound: the API stack has no session middleware, and a signed-in session alone gets 401; site routes never read `Authorization`; there are no CORS headers, so a browser can't send a token cross-origin | `bearer-parsing-test` |
| Types never reachable (`user`, `ical-url`, `api-token`) | Sound, even for a token granted every group, read or write | `unreachable-types-test` |
| Group scoping | Sound for reads and writes; unknown and forbidden types look identical | `list-test`, `types-test` (api_test), `group-scope-write-test` |
| Sensitive and archived on reads | Sound (agrees with 097): lists must ask and hold the grant; by-id reads need the grant; logs under a hidden parent stay hidden | `list-test`, `get-test` (api_test) |
| Sensitive and archived on writes | Partly disagrees with 097: flags and hidden records were sound, but relation targets weren't (finding 5) | `visibility-write-test`, `hidden-relation-target-test` |
| User scoping | Sound: every read and write resolves through the token's `user/id` | `get-test`, `tx-test` (api_test), `cross-user-write-test` |
| `tx` protected fields (`user/id`, `xt/id`, meta, `airtable/*`, hidden and derived fields, timer `running`) | Sound: refused with an error, not silently dropped | `protected-fields-test` |
| `tx` other users' records and relations | Sound: update, delete, `expect` and dry run all say "not found" without revealing values; single and set relations to another user's records are refused | `cross-user-write-test`, `tx-test` |
| Dry run | Sound: same checks as a commit and writes nothing; a delete's `before` appears only for visible records | `tx-test`, `cross-user-write-test` |
| Cronometer (Nutrition, Biometrics) and Activities groups | Sound: never writable, even with a tampered write grant; raw payloads stay out of responses; the exercise-session link is a bare id | `read-only-groups-test`, `activities-group-test` (api_test) |
| Request size | Finding 1 (API), finding 8 (site) | `body-size-limit-test`, `site-body-limit-test` |
| Transport | Finding 15 | prod check, 2026-10-19 |
| Op and page caps | Sound: 200 ops per `tx`, `limit` 1–500 | `api/max-ops`, `api/max-limit` |
| Brute force and rate limiting | Finding 10 | — |
| Logging | Authorization headers are never logged (Biff logs method, path and status only); query values are finding 7; `wrap-json-errors` logs the exception, not the request | `middleware.clj`, `api.clj` |
| Profiling | Finding 4. Magic-link tokens that end up in profiler keys are lowercased and mangled, so they can't be reused | `observability-test/route-key-cardinality-test` |
| Error reports | Findings 2 and 14 | `malformed-body-test`, `site-body-limit-test` |
| Response caching | Finding 3 | `no-store-test` |

## Validation

- [x] Each fix has a test against a real XTDB node, written failing first, plus its own commit
- [x] Each "sound" verdict is backed by a named test or code reference
- [x] `just validate`: 245 tests / 0 failures (2026-10-22, after rebasing onto `dev` at `fafe84e`)
- [x] `just e2e-test api-tokens`: passes against `biff dev` on this branch (2026-10-19, and again 2026-10-22 after the rebase).
  After screenshots only: no before set, since the only old-code server refused the e2e login
- [x] User answered the questions above (2026-10-19)
- [x] The fix commits reached `main` in the 2026-10-25 push (`5236231`).
      They are ancestors of the production build `b41cee67` recorded in roadmap 105.

## Scope

The work needed no production actions:
no App Platform settings, secret rotation, or migrations.
The branch reached `main` in the 2026-10-25 push (`5236231`).
Findings describe each problem and its fix, not how to exploit it.

## Context

- API design: [061-ai-assistance.md](./061-ai-assistance.md)
- Prior pass: [099-security-audit.md](./099-security-audit.md) (originally `097-security-audit.md` on `security-audit`),
  and the relation-ownership follow-up [103-relation-ownership-checks.md](./103-relation-ownership-checks.md)
  for the CRUD side of finding 5
- Surface built in `a82c7e8`, `53ceaf0`, `da73924`, `5b6d2e9`
- New guards: `src/tech/jgood/gleanmo/middleware/body.clj`
  (body cap in `wrap-base-defaults`, malformed bodies in both route stacks)
  and `src/tech/jgood/gleanmo/api/middleware.clj` (JSON refusals, `no-store`)

## Progress

- Historical checkout (2026-10-22): `~/projects/gleanmo.worktrees/agent-api-security`, branch `agent-api-security`, not pushed
- Merged: the fix commits reached `main` in the 2026-10-25 push (`5236231`); the `agent-api-security` branch is deleted
- Completed: findings 1–6, 8 and 14 fixed; 9–13 and 15 accepted; every area has a verdict
- Remaining: none
- Validation: see above
- Blockers: none
- Next action: none; the unit closed 2026-12-13

## Notes

- Merging with `security-audit` conflicts in `test/tech/jgood/gleanmo/test.clj`
  and `src/tech/jgood/gleanmo/middleware.clj`; keep both sides of each.
  In `middleware.clj` both add requires (`clojure.string` twice),
  and `wrap-base-defaults` needs this branch's `body/wrap-limit` line
  plus that branch's own `wrap-log-requests`.
  The conflict in `roadmap/061-ai-assistance.md` exists between `dev` and `security-audit` already.
- The profiler cap (finding 4) also affects site routes,
  because the profiler wraps the whole handler.
