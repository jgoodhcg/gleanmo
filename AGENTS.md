# AGENTS

Follows `AGENT_BLUEPRINT.md` (version: 2026-12-04.1)

## Herdr Tab Naming

- When asked to rename a Herdr tab (only when the user asks), follow `AGENT_BLUEPRINT.md` `[BP-WF-HERDR]`.

## Project Overview

Gleanmo is a personal quantified-self web app built in Clojure 1.11.1 with Biff, XTDB (RocksDB for local development and PostgreSQL-backed in production), Rum + HTMX + Tailwind for UI, and ECharts for charting. It uses email-based auth with reCAPTCHA and tick/cheshire for time/JSON.

## Repository Visibility

- Visibility: public
- Before staging or committing, apply `AGENT_BLUEPRINT.md` `[BP-PUBLIC]` and `[BP-WF-COMMIT]`.

## Stack

- Clojure 1.11.1
- Biff + Rum + HTMX + Tailwind + ECharts
- XTDB (RocksDB locally; PostgreSQL-backed in production)
- Deployed as a container on DigitalOcean App Platform — see [Deployment](#deployment)

## Environment

- Version manager: Clojure CLI / Java
- Version file: `deps.edn`
- Lockfile: none; dependencies are pinned in `deps.edn`
- Setup: `clj -P`
- Worktrees: before asking the user to run `biff dev`, make sure
  `config.env` sets `PORT` and `NREPL_PORT` to ports no other checkout is
  listening on (`lsof -ti tcp:<port> -sTCP:LISTEN`). A fresh `config.env`
  has no `PORT` and tries 8080/7888.
- Script-name deviations (user-approved compatibility transition, `BP-ENV-SCRIPTS`): `just dev`, `just build`, and `just start` expose the existing Biff development task, uberjar build, and built jar runtime. Existing Biff commands and validation recipes remain supported. Full caller migration is tracked in `roadmap/106-standard-script-names.md`. No separate type checker applies to Clojure.

## Deployment

**Production deploys are triggered by pushing to `main`.** DigitalOcean App
Platform watches the GitHub repo (`origin`, the only remote) and builds on every
commit to `main`. Work happens on `dev`; shipping means merging `dev` → `main`
and pushing. There is no deploy command to run.

The user performs production actions personally — the merge/push that deploys,
and any `--target prod` migration. Agents prepare and verify; they do not ship.

### Do not use `biff deploy` or `biff soft-deploy`

They are Biff-starter defaults for the rsync/ssh hosting model this project does
not use, and `resources/config.edn` still carries their inert config
(`:biff.tasks/deploy-cmd` points at a `prod` git remote that does not exist,
`:biff.tasks/deploy-untracked-files` lists `config.env`). Running `biff deploy`
would attempt to rsync the working tree — including the local `config.env` — to
`app@gleanmo.com`. Treat that config as dead weight, not as documentation of how
this app ships.

### How prod gets its configuration

From App Platform environment variables, **not** from `config.env`. The
`Dockerfile` copies only `src`, `dev`, `resources` and `deps.edn`; `config.env`
never enters the image. Aero's `#biff/env` / `#biff/secret` read real
environment variables first and fall back to `config.env` only when running
locally.

Consequences worth remembering:

- Editing local `config.env` cannot affect production, and cannot break it.
- A new config key needs to be added in the App Platform dashboard as well as
  in `config.env`, or prod gets `nil` while local works.
- `--target prod` migrations run **from the developer's machine over the
  network**, so they need the prod `XTDB_JDBC_URL` copied from the App Platform
  dashboard into the local `config.env` first.

### Build and runtime

Multi-stage `Dockerfile`: `clojure:temurin-25-tools-deps-alpine` builds the
uberjar via `clj -M:dev uberjar`, then the jar is copied into
`eclipse-temurin:25-alpine`. The runtime image sets `BIFF_PROFILE=prod`,
`HOST=0.0.0.0`, and exposes 8080.

Every deploy is a fresh container, so a full process restart is guaranteed. That
matters more than it looks: `use-chime` schedules scheduled tasks only at system
start, and `malli-opts` in `gleanmo.clj` snapshots the schema registry at load.
Both are satisfied for free here — but they are exactly what a hot-reload
shortcut would silently break.

### CI is not a deploy gate

**Currently disabled (2026-12-16).** The `Validate` workflow was turned off in
GitHub (`gh workflow disable Validate`) because it gated nothing and its only
recent failures were flaky Maven downloads on duplicate `main` runs. The file is
kept; re-enable with `gh workflow enable Validate`. While it is off, local
`just validate` and `just e2e-test-all` are the only checks, cloud agents get no
CI results back from a push, and any section below that says "CI runs" or
"defer to CI" describes the workflow for when it is re-enabled.

When enabled, `.github/workflows/validate.yml` runs lint → format → test → e2e on pushes to
**every** branch. App Platform's autodeploy reacts to the push, not to the
Actions result, so a red build can still deploy. Run `just validate` and
`just e2e-test-all` locally *before* merging to `main` rather than relying on CI
to catch it in time.

### Logs and app state

`biff logs` ssh's to a server that does not exist here. Use the App Platform
dashboard, or `doctl` (installed locally): `doctl apps list`, then
`doctl apps logs <app-id> --type run --follow`.

## Commit Trailer Template

Store a template, not concrete runtime values. Fill it at commit time using `references/commit-attribution.md`.

```text
Co-authored-by: [AI_PRODUCT_NAME] <[AI_PRODUCT_EMAIL]>
AI-Provider: [AI_PROVIDER]
AI-Product: [AI_PRODUCT_LINE]
AI-Model: [AI_MODEL]
```

`[AI_MODEL]` is the exact runtime model ID (for example, `gpt-5.6-sol`), never a family label such as `GPT-5`.

## Validation Commands

| Level | Command | When | Cost |
|-------|---------|------|------|
| 1 | `just lint-fast` or `just lint-fast <files>` | **After every Clojure edit** — run aggressively | ~200ms |
| 2 | `clojure_eval` (pure reads only) | Quick data checks / schema validation | ~1s |
| 3 | `just check` | After completing a subtask or batch of changes | ~10-15s |
| 4 | `clj -M:dev test <namespace>` | Specific logic changes | ~20-30s |
| 5 | `just validate` | Before commits / significant changes | ~60s+ |
| 6 | `just e2e-screenshot /path` | After UI changes (requires user-run dev server) | varies |
| 7 | `just e2e-flow <name>` | User flow regression checks (requires user-run dev server) | varies |
| 8 | `just e2e-shot-series` | Visual-timeline tick — capture every manifest route at session start of UI work, and before committing UI changes (requires user-run dev server) | varies |

### File-Type Specific Validation

**Clojure files (`.clj`, `.cljs`, `.cljc`):** Run `just lint-fast <files>` after every edit.

**Roadmap files (`roadmap/*.md`):** No automated validation. Manually verify:
- Frontmatter has required fields: `title`, `status`, `description`, `created`, `updated`, `tags`, `priority`
- Status is one of: `draft`, `ready`, `active`, `done`, `dropped`
- File is listed in `roadmap/index.md` under the correct status section
- `updated` field reflects current date when editing existing work units

**Other markdown files:** No automated validation required.

### Environment Detection

At the start of a session, detect your environment by running:

```sh
which java && java -version 2>&1 | head -1
which clj-kondo
```

- **Full environment** (java + clj found): Use all validation levels (1-7) as described above.
- **Lint-only environment** (no java, clj-kondo found): Use Level 1 only. Defer Levels 3-7 to GitHub Actions CI (currently disabled — see [CI is not a deploy gate](#ci-is-not-a-deploy-gate); flag unrun levels to the user).
- **Bare environment** (no java, no clj-kondo): Run `./script/setup-cloud-lint.sh` first, then operate as lint-only.

### Lint version parity

CI's clj-kondo is **pinned** (see `CLJ_KONDO_VERSION` in `.github/workflows/validate.yml`). Local and CI must run the same version — otherwise code can pass `just lint-fast` locally and fail in CI (a newer CI clj-kondo flags checks the local one doesn't), or vice versa. This exact skew caused repeated red CI runs in mid-2026.

Verify parity at session start:

```sh
clj-kondo --version    # must match .github/workflows/validate.yml CLJ_KONDO_VERSION
```

If they differ, reinstall the pinned version locally (macOS, Apple Silicon — adjust arch otherwise):

```sh
v=v2026.07.24   # whatever CLJ_KONDO_VERSION is pinned to
curl -sL "https://github.com/clj-kondo/clj-kondo/releases/download/${v}/clj-kondo-${v#v}-macos-aarch64.zip" -o /tmp/kondo.zip
unzip -o /tmp/kondo.zip -d /tmp/kondo
brew unlink clj-kondo 2>/dev/null || true   # stop shadowing if brew-installed
sudo install /tmp/kondo/clj-kondo /usr/local/bin/clj-kondo
clj-kondo --version
```

**Bump rule:** when upgrading, change `CLJ_KONDO_VERSION` and `CLJ_KONDO_SHA256` in the workflow, the version and hashes in `script/setup-cloud-lint.sh`, AND reinstall locally in the same change. CI and the script refuse a download whose hash doesn't match. Homebrew lags GitHub releases, so `brew upgrade` is not a reliable way to match the pinned version.

### Cloud Environment Setup

Remote/cloud agentic runtimes (Ubuntu 24+) that lack a JVM must run the setup script on first use:

```sh
./script/setup-cloud-lint.sh        # installs standalone clj-kondo to ~/.local/bin
export PATH="$HOME/.local/bin:$PATH"
```

This installs a ~30MB static binary with no JVM or Clojars dependency. After setup, `just lint-fast` works identically to local environments.

**Cloud agents must not run** Levels 2-7 commands (`clojure_eval`, `just check`, `clj -M:dev test`, `just validate`, e2e commands). These require a JVM and/or running dev server that cloud environments do not have.

### CI Feedback Loop (cloud agents — inactive while CI is disabled)

After pushing a commit, cloud agents can check CI results using `gh`:

```sh
gh run watch --exit-status   # wait for the validate workflow to complete
gh run view --log-failed     # on failure, view only the failed step logs
```

The `validate` workflow cascades: **lint-fast → format → test → e2e**. A failure in any stage cancels downstream stages, so the first failure reported is the one to fix. After fixing, push again and re-check.

### Adding a Clojure test namespace

`clj -M:dev test` does **not** discover test files. `run-tests` in `dev/tasks.clj`
requires `tech.jgood.gleanmo.test` and then runs whatever is already loaded, so
a new namespace runs only if `test/tech/jgood/gleanmo/test.clj` requires it.
Add it there in the same change.

Miss that and the file passes when you name it explicitly
(`clj -M:dev test <namespace>`) while `just validate` and CI never run it —
green, and covering nothing. Same failure mode as the `test:workout` incident
below, with no error message at all.

### Adding an e2e test

CI runs **every** `e2e/scripts/test-*.ts` — the workflow discovers them rather
than listing them, so a new test is covered the moment the file exists. Two
things are required of a new test, and both are enforced:

1. Name the file `test-<name>.ts`. Files outside that pattern never run.
2. Add a matching `"test:<name>"` script to `e2e/package.json`. The workflow
   checks for it up front and fails with a clear error if it's absent.

No `justfile` target and no workflow edit are needed — `just e2e-test <name>`
runs any test by name, and `just e2e-test-all` runs the same set CI does.

A test that genuinely cannot run in CI goes in the `E2E_SKIP` env var in
`.github/workflows/validate.yml` **with a comment saying why**. Silence is not
an option: the alternative is what happened to `test:workout`, which passed
locally for a day while the screen it covers broke in real use under a green
checkmark.

## Allowed Commands

- `just lint-fast` — fast standalone clj-kondo lint (for Clojure files only)
- `just lint-fast <files>` — lint specific changed Clojure files only (fastest)
- `just check` — format + lint via JVM (periodic validation)
- `just validate` — full validation
- `clj -M:dev test` — run all tests
- `clj -M:dev test <namespace>` — run a specific test namespace
- `clj -M:cljfmt check src test` — formatting check
- `clj -M:cljfmt fix src test` — formatting fix
- `clj -M:lint --lint src --lint test` — clj-kondo lint
- `just e2e-install` — install Playwright and browsers (one-time)
- `just e2e-test <name>` — run one e2e test (requires dev server)
- `just e2e-test-all` — run every e2e test, the set CI runs (requires dev server)
- `just e2e-screenshot /path` — screenshot a route (requires dev server)
- `just e2e-screenshot-full /path` — full-page screenshot (requires dev server)
- `just e2e-flow <name>` — run a UI flow (requires dev server)
- `just e2e-shot-series` — capture one visual-timeline tick of every manifest route (requires dev server)

## Local Browser Validation Authorization

Agents run the documented E2E tests, screenshot commands, and series captures without asking for confirmation.
This authorization includes localhost requests and fixture reads/writes in dedicated local-dev test accounts.
It also includes launching the browser and writing generated screenshots inside the repository.
These actions are exempt from the confirmation rules below.
The user must still start the dev server; if it is unavailable, ask the user to start it.
Production access, migrations, and changes to personal accounts are not covered by this authorization.

## Require Confirmation

- Any server, REPL, watcher, or long-running process
- Network calls, paid services, or anything that spends money
- Database writes, migrations, or data changes (including read-only queries on live DB)
- Publishing, deployments, or uploads
- Destructive commands or overwrites
- Writing outside the repo boundary
- Installing or upgrading dependencies
- Running unfamiliar scripts
- `(require ... :reload)` in nREPL
- Before using a vendor-hosted feature (for example, Claude Artifacts), confirm with the user unless they asked for it. Apply `AGENT_BLUEPRINT.md` `[BP-VENDOR]`.

## User Shell Aliases

The user has `biff` aliased to `clj -M:dev` in their shell.
For reserved operations, suggest `just dev`, `just build`, and `just start`.
For other Biff tasks, keep the `biff` shorthand, such as `biff notebook`.
The user must start servers, REPLs, and other long-running processes.

## Never Run

- `just dev` or `just start` — server aliases; the user must start them.
- `clj -M:dev dev` / `biff dev` — dev server (user must run)
- `clj -M:dev notebook` / `biff notebook` — Clerk notebook server (user must run)
- `clj -M:repl` — REPL (user must run)
- `lein repl` — REPL (user must run)
- `biff deploy` / `biff soft-deploy` — wrong hosting model entirely, and would
  rsync local `config.env` to a stale host; see [Deployment](#deployment)
- Any push or merge to `main` — that is what deploys to production (user must run)

## Project-Specific Rules

- `BP-WRITE-04` exemptions: none.

- Always include commit trailers (Co-authored-by, AI-Provider, AI-Product, AI-Model) using the template above.
- User control: never assume database state; ask the user if unsure.
- Roadmap driven: canonical roadmap lives in `roadmap/` with `index.md` as canonical state and `README.md` as catalog.

UI/UX patterns
- Visual design follows `.interface-design/system.md` (Spacedash v1, chosen 2026-11-21). Read it before any UI change. Its three rules apply everywhere: bold color only on pressable things, only running items blink, and one look per kind of control. Do not invent per-screen variants; change the system file (and its Decisions table) instead.
- CRUD inputs must include `data-original-value` for changed-field highlighting.
- Standard inputs are handled by `src/tech/jgood/gleanmo/crud/forms/inputs.clj`; custom inputs must add the attribute.
- `main.js` applies the comparison and `border-neon-cyan` class for inputs, textareas, and Choices.js widgets.
- Prefer existing enhanced components over bespoke ones: searchable selects use Choices.js (`data-enhance "choices"`) everywhere, including custom (non-CRUD) screens. Do not hand-roll a select/autocomplete/dropdown widget — even when a design mockup shows one — without a compelling functional reason Choices.js cannot meet AND explicit user sign-off. Consistency across the app beats per-screen polish; restyle the shared component instead of replacing it.
- When implementing from a design mockup, treat the mockup as layout/copy/visual intent, not as a mandate to rebuild interaction primitives the app already has.

Database layer
- When reading or writing the database, call functions in `src/tech/jgood/gleanmo/db/queries.clj` / `db/mutations.clj`; never call `xt/q`, `biff/q`, `xt/entity`, or `xt/entity-history` outside those two files. (`xt/db` for snapshot refresh and `:xt/id` keywords are fine anywhere.)
- When a needed query doesn't exist, add it to `db/queries.clj` rather than inlining it at the call site.
- Define every public function in `db/queries.clj` and `db/mutations.clj` with Tufte's `defnp`, not `defn`. `wrap-request-profiling` times each request as one `:handler` span; only `defnp` functions show up inside it. A plain `defn` query is invisible on the performance dashboard, so a slow page shows handler time with no breakdown (this hid `/app/task/today` in 2026-10). Use `defnp-` for a private helper when it is a separate cost worth its own span.
- When adding a list/feed/count query, follow the scan-then-pull pattern: minimal index-only tuple scan (user + type + sort key only), then `fetch-entities-by-ids` for the page, post-filtering sparse flags (deleted/sensitive/archived) on pulled docs. XTDB 1.x runs each `(not ...)` clause as a per-row subquery — keep them out of hot-path scans. See `roadmap/013-dashboard-performance.md`.
- When reading user visibility settings, use `resolve-user-settings` (ctx-first), not `get-user-settings` directly.
- Fetch-all-then-filter is a rule violation even when it goes through `db/queries.clj`: calling `all-for-user-query` (or similar) and filtering in the app namespace for a parent-scoped subset (e.g. one session's sets) or a recent-N slice counts as "a needed query doesn't exist" — add a targeted query instead. Parent-scoped reads get equality-bound where clauses (cost tracks the parent, not user history); recent-N reads get scan-then-pull with a limit. Examples: `sets-for-session`, `lines-for-sets`, `recent-lines-for-user`.
- Why `:limit` doesn't rescue an inline pull: in XTDB 1.x, `(pull ?e [*])` in the `:find` runs for **every matching row before** `:order-by`/`:limit` are applied, so a "recent 5" query with an inline pull still fetches every document the where clauses match. The fix is scan-then-pull: an index-only query (`:find [?e ?sort]`, no pull), sort/truncate the tuples in Clojure, then `fetch-entities-by-ids` on the survivors. Inline pull is fine only when the where clauses already bound the match set to what you'll return (e.g. equality on a parent id).
- Public functions in `db/queries.clj` describe **intent** (`:since`, `:limit`, `:order-key`); private ones carry engine tricks. A plain-Postgres implementation must be able to satisfy every public signature without knowing any XTDB specifics — that interface is the spec for a database swap, so nothing engine-shaped belongs in a public argument.

### XTDB 1.x query shape — check it, don't reason about it

XTDB orders join **variables** by estimated cardinality, then reads each clause as `:ave` (seek by value, yield entities) or `:aev` (per entity, look up its value), and leapfrogs the resulting streams on `?e`. Four consequences, all measured:

- **When one clause is genuinely selective, the others are near-free.** A sparse `[?e :exercise-session/running true]` answers in 0.18ms against 40k rows with `:user/id` **and** `::sm/type` both kept, against 315ms for the equivalent set difference. Reach for selectivity — never for removing user scoping.
- **When nothing is selective, cost tracks result size × clause count.** Extra clauses then multiply without dividing.
- **A range only prunes if its variable precedes `?e` in the join order.** Bound clauses lower `?e`'s estimated cardinality, which promotes `?e`, which demotes the range to a post-filter. Adding `[(>= ?t since)]` to a user+type scan bought 20%; letting the range drive the scan was 15x.
- A type-specific attribute already implies the type, so `[?e ::sm/type :habit-log]` beside `[?e :habit-log/timestamp ?t]` is pure cost.

Verify rather than assume: `-Dorg.slf4j.simpleLogger.log.xtdb.query=debug` prints `:triple-clause-var-order` and `:join-order :ave|:aev` per clause, and `xt/attribute-stats` gives per-attribute document counts. Method and a worked example: `roadmap/074-query-shape-audit.md`.

**Absence is not indexable.** "Has no end value" costs a full scan; a sparse flag is one lookup. Materializing a state as a positive fact is the right fix *where the state is a real domain concept* (`<entity>/running`). It is not a licence to invent composite attributes that fake an index the engine lacks — that puts an engine workaround in the data model, the one layer a database swap cannot follow.

### Anti-pattern: write, then read through the same `:biff/db`

`:biff/db` is an **immutable XTDB snapshot taken when the request arrived** (Biff's `assoc-db` middleware calls `(xt/db node)` once per request). Writing during a request does **not** advance it. So this silently renders the page as it looked *before* the action:

```clojure
;; WRONG — reads the pre-write snapshot, renders stale state
(mutations/update-entity! ctx {...})
(render (queries/whatever (:biff/db ctx) ...))
```

The failure is invisible in review — `(fetch-thing ctx)` looks identical before and after a write — and **self-concealing in manual testing**, because the data is correct; only the response is stale, so reloading the page shows the right answer.

Biff's docs say `submit-tx` calls `xt/await-tx` "so you can read your writes." That means the write is *indexed* — a **new** `xt/db` will see it. It does not refresh a snapshot you already hold. (Biff knows this: `submit-with-retries` refreshes `:biff/db` internally for its retry loop, but that fresh ctx never reaches the caller.)

**Preferred fix — don't read at all.** Mutation handlers must write and `303` back to the page, the way `start-timer`, `stop-timer`, and the CRUD handlers do. The follow-up GET is a new request with a fresh snapshot, so every region of the page becomes consistent at once with no partial-refresh wiring to maintain. Applies to HTMX-triggered mutations too: use a plain `biff/form` post rather than `hx-post` when the result is "this page changed."

**When a handler genuinely must render its own response** (a fragment that would be wasteful to reload, an inline row update), refresh the snapshot explicitly first:

```clojure
(mutations/update-entity! ctx {...})
(let [ctx (assoc ctx :biff/db (xt/db node))]   ; node from :biff.xtdb/node
  (render ...))
```

See `app/task.clj` and `crud/inline.clj` for that pattern. `xt/db` for snapshot refresh is explicitly allowed outside `db/queries.clj` (see the rule above). History: this bit the timer relocate action — `roadmap/066-unified-timer-page.md`.

Code style
- Namespaces use `tech.jgood.gleanmo.*`.
- Kebab-case for functions/vars; PascalCase for records/types.
- Group imports: `clojure.*` > external libs > project namespaces.
- Docstrings required for public functions.
- Prefer data-driven validation over `try/catch`.

Testing philosophy
- When work touches UI, run `just e2e-shot-series` before edits under `AGENT_BLUEPRINT.md` `[BP-WF-VISUAL]`.
- Unit tests for logic and compilation verification; avoid brittle tests.
- E2E for user-facing flows and UI changes.
- **Dark mode is the default for every e2e test, screenshot, and series capture.**
  - When a script opens a browser, use `launchBrowser()` from `e2e/scripts/browser.ts`. Playwright's own `chromium.launch()` renders the app in light mode.
  - When you inspect the UI through any other browser tool, set `prefers-color-scheme: dark` before taking a screenshot.
  - Before reporting visual results, open the images and confirm that they show the dark theme.
  - Capture light mode only when the user asks or the change affects light-mode styling. Capture it in addition to dark, with `E2E_COLOR_SCHEME=light`. Both runs write the same filenames, so copy the dark images elsewhere first.
- Before/after screenshots for UI changes: run the relevant `just e2e-test <name>`
  suite **before** starting edits, then again **after**, using the
  `SCREENSHOT_PHASE` env var to prefix filenames:
  ```
  SCREENSHOT_PHASE=before just e2e-test today-mobile   # baseline
  # ... make UI changes ...
  SCREENSHOT_PHASE=after just e2e-test today-mobile    # new state
  just e2e-screenshot-pairs today-mobile               # every name must pair
  ```
  This produces paired files in `e2e/screenshots/` for changelogs and blog posts:
  `before-today-mobile-01-desktop-collapsed.png` / `after-today-mobile-01-desktop-collapsed.png`.
  Without the env var, screenshots use no prefix (default behavior for CI).
  Use `just e2e-test <name>`, not the older `e2e-test-<name>` recipes: it deletes
  that phase's earlier files for the test first, so a stale shot from a previous
  run can't pass for a current one.

  **A screenshot name identifies a screen, not a design.** The name passed to
  `captureScreenshot` is the key that pairs a before with an after, so it has to
  outlive the change it documents:
  - Name the route, state, and viewport (`03-goals-page`, `04-mobile`), never
    the design's vocabulary (`dashboard`, `card`, `ruler`, `list`). A redesign
    that keeps a screen keeps its name, even if the old word no longer fits.
  - Each number is used once in a test. A new screen takes the next unused
    number; a screen the change removes retires its name, and the name is not
    reused.
  - When a change splits or merges screens, the old shot of a URL is the
    "before" of whatever that URL becomes: copy it under the new name rather
    than leaving the after unpaired.
  - Run `just e2e-screenshot-pairs <name>` before reporting. Anything it lists
    is a rename to fix, or a screen added or retired by the change, which the
    report must say.
  - Take the baseline before editing. If edits already exist, don't stash while
    the user's `biff dev` runs; it can leave the old or new code loaded either
    way. Look at the before images and confirm they show the old UI.
- **Visual timeline (series capture) — separate from before/after pairs.** The
  paired `SCREENSHOT_PHASE` workflow above is per-change changelog art. For an
  ongoing progression / timelapse series, agents capture **every manifest
  route** at mobile + desktop in one timestamped directory:
  ```
  just e2e-shot-series
  ```
  Output lands in `e2e/screenshots/series/<ISO-timestamp>/` with a
  `metadata.json` sidecar (git SHA, branch, dirty status/fingerprint, per-route
  status). The route list is the canonical `e2e/scripts/manifest.ts` — update
  it in the same PR when navigation changes so every tick stays comparable
  (same routes, same viewports, same wait conditions = frames that line up for
  a timelapse).

  **Before making UI edits, run `just e2e-shot-series` yourself and wait for the baseline result.**
  Do not ask the user to run or approve local browser validation.
  Do not start the user's dev server.
  A prior successful tick from the current source state counts; the user can explicitly waive the baseline.
  The command creates or advances the dedicated local-dev series account under the authorization above.
  When the working tree is dirty, capture its current state and report that fact.
  Dirty captures record status and a source fingerprint in metadata.

  Run another tick before committing UI changes — even if you think nothing
  visible moved. This is how the progression archive gets a regular heartbeat
  instead of only capturing sessions that happened to touch UI. Per-route
  one-offs (`just e2e-screenshot /path`) and per-change before/after pairs are
  still appropriate for narrow, non-series work.

Styling rules
- Do not use `px` values in Tailwind class names; use named sizes.

Parens fix attempts
- Limit to three fixes; if still failing, stop and ask for guidance.

Schema conventions
- Schemas live in `src/tech/jgood/gleanmo/schema/` and follow the standard field ordering with `:closed true`.
- Register new schemas in `src/tech/jgood/gleanmo/schema.clj`.
- Add new field types by updating schema registry, input renderer, form converter, and list formatter in that order.
- Boolean attributes are past-tense state words with no `?` suffix (`sent`, `archived`, `interrupted`). `reading-log/finished?` predates this rule; don't copy it.
- Every measured value has a sibling `<field>-unit` enum, even when the enum has one member (`bp-systolic` + `bp-systolic-unit [:enum :mmhg]`). Units never go in field names, and imports store the unit they were given rather than converting. `exercise-line/weight` + `weight-unit` is the model. Known exceptions: `exercise-line/duration-seconds` predates the rule and has production data — don't copy it; nutrient maps (`food/nutrients`) take units from the nutrient table, because a unit beside each of ~95 values per row would just repeat it. Decided 2026-10-12 in `roadmap/056-cronometer-integration.md`.

### Temporal fields and imported values

- Before proposing new fields, inspect the closest existing schemas, readers, and import transforms.
- Cite the existing patterns used by the proposal. Identify new conventions explicitly.
- Use `timestamp` for point events and `beginning`/`end` for intervals.
- Calculate application duration from interval boundaries. Do not duplicate it in generic duration fields.
- Preserve upstream duration and other original attributes in raw lineage.
- Promote source-only attributes into the source namespace only when a reader needs them.
- Preserve original imported measurements and units. Perform conversions when reading.
- Reuse the importer's existing time conversion helper and timezone policy.
- For Cronometer, interpret wall-clock times in `user/time-zone`; preserve its offset without using it.
- Establish whether upstream time means start, end, or logging time before deriving boundaries.
- Mark derived boundaries using applicable existing provenance conventions, including `auto-started` and `auto-ended`.
- Do not extend midnight or wake-time fallback behavior from another entity without an explicit domain rationale.
- For date-only records, justify the temporal representation. `nutrition-day/day` is a specific precedent, not a universal rule.
- Explain missing-time behavior and validate relationships between temporal fields.
- Missing interval boundaries do not imply a running timer. Declare `running` only for timer-enabled entities.

### Changing a field that already has data — add, don't rewrite

Once an entity has documents in production, changing a field's type or meaning in place is off the table. Add a new attribute alongside the old one and mark the old one deprecated with `:hide true` so forms stop writing to it. No migration, and existing documents stay valid.

**Readers use the new attribute only — don't write fallback chains.** The deprecated field stays in the schema for one reason: these maps are `:closed true`, so removing an attribute that documents still carry would fail validation on their next write. Historical values remain on disk if they are ever wanted; nothing in the app looks at them, and records predating the new field simply show nothing for it.

`task/effort-score` supersedes `task/effort` this way (`task_schema.clj`). `bm-log`, `habit`, and `meditation` carry older examples of the same pattern.

The exception is an entity whose data has not been ported yet — schema, ingester, and seeds can all change together because the only copies live in Airtable and a re-runnable dev import. `symptom-log` and `mood-log` were converted in place on exactly that basis. Once the prod run happens, they fall under the rule above.

### Ratings — ordinal enums stay enums

Storing a rating as `:number` is a claim that arithmetic on it is meaningful — that means, variances, and correlations over the field would describe something real. A rating earns `:number` plus a `:crud/scale` only when the **spacing** between points carries that meaning, not merely their order.

- **Earns a number:** `symptom-log/severity-score`, `task/effort`, `mood-log/stress` — Fibonacci-spaced, because the gap from 8 to 13 is meant to dwarf the gap from 1 to 2. `mood-log/valence` and `arousal` — evenly spaced, because they are circumplex coordinates and the geometry depends on equal steps.
- **Stays an enum:** `bm-log/bristol` (a published clinical form taxonomy — "mean Bristol 3.5" describes no stool that exists), `bm-log/urgency`, `bm-log/blood`, `bm-log/ease-of-passage`. These are ordered but not spaced, and every question you'd ask of them is a `count` or `group-by`.
- An `:n-a` member is a strong signal the field is categorical. A measurement has no value for "not applicable"; absence is how a number says that.

`:crud/scale` is a vector of `[number label]` pairs on a `:number` field. `render :number` turns it into a select showing `"5 — Medium"`, and a stored value that isn't on the scale keeps its own option so editing a record never silently rewrites it. Numeric malli enums (`[:enum 0.5 1 2]`) are not the mechanism — they route to `render :enum`, which calls `name` on each option and throws on numbers.

### Legacy meta fields — never on new schemas

`sm/legacy-meta` (`tech.jgood.gleanmo.schema/created-at|deleted-at|type`) exists only for entities that already had documents written under those old attribute names before the `tech.jgood.gleanmo.schema.meta` namespace was adopted. Every schema permitted to carry it already does. **Do not append `(concat sm/legacy-meta)` to any new schema** — new entities use only the `::sm/*` meta fields.

### Airtable lineage fields

Any entity that participates in an Airtable migration must carry metadata for traceability. There are two categories:

**Direct imports** (1:1 with an Airtable record — e.g., book, reading-log, medication-log):
```clojure
[:airtable/id           {:optional true} :string]   ; Airtable record ID
[:airtable/created-time {:optional true} :instant]   ; Airtable creation timestamp
[:airtable/ported-at    {:optional true} :instant]   ; when we imported it
```

**Derived entities** (created from field values in other records — e.g., book-source from "from" strings, location from "location" strings):
```clojure
[:airtable/ported-at {:optional true} :instant]      ; when it was created during migration
```

**Original value fields** — when a value is transformed during migration (e.g., Airtable "couch" → location "Living room"), preserve the original with an `airtable/original-*` field:
```clojure
[:airtable/original-location {:optional true} :string] ; raw Airtable value before mapping
```

All `airtable/*` fields are optional and must not affect entities created through the app UI. See `roadmap/archived/053-airtable-metadata-consistency.md` for known inconsistencies in already-deployed schemas.

New entity checklist — when adding a new entity, complete ALL of these steps:

Before implementation, review temporal fields and imported-value ownership against existing schemas (see “Temporal fields and imported values”).

1. Define schema in `src/tech/jgood/gleanmo/schema/` with standard field ordering
2. Register ID type and schema in `src/tech/jgood/gleanmo/schema.clj`
3. Create `src/tech/jgood/gleanmo/app/<entity>.clj` with `crud-routes` (and timer/viz routes if applicable)
4. Register the entity key in `crud-entities` set in `src/tech/jgood/gleanmo/app.clj`
5. Register routes in the route vector in `src/tech/jgood/gleanmo/app.clj`
6. Add to entities dashboard in `src/tech/jgood/gleanmo/app/dashboards.clj` (or activity logs dashboard for log entities)
7. Add sidebar Quick Add link in `src/tech/jgood/gleanmo/app/shared.clj` (for log entities)
8. Add to timers dashboard in `src/tech/jgood/gleanmo/app/timers.clj` (if timer-enabled)
9. Declare `[:<entity>/running {:optional true :hide true} :boolean]` beside
   `beginning`/`end` (if timer-enabled) — see below
10. Add to smoke test in `e2e/scripts/test-smoke.ts`

### Timer entities must declare a `running` flag

Step 9 is the one with no error message. `db/mutations.clj` derives
`<entity>/running` at write time for exactly those entities whose schema
declares it — declaring the attribute *is* the opt-in, which is why there is no
list of timer types in the db or app layer to keep in sync.

Omit it and nothing fails: the timer starts, stops, and displays correctly.
What you lose is the index. `active-timers-for-user` falls back to computing
"has a beginning, no end" as a set difference over the entity's entire history,
which is the ~315ms-vs-0.18ms regression `roadmap/071-timer-running-flag.md` exists
to remove — and it degrades as the user logs more, so it looks fine on a new
entity and rots.

The flag is `:hide true` because it is derived state, not a field; an un-hidden
one renders as a user-editable checkbox in the generic CRUD form. And it is
**dissoc'd, never set `false`**, when the interval closes — sparseness is what
keeps the lookup proportional to the number of running timers rather than to
history.

## Decision Artifacts

- For high-impact or irreversible decisions, record a decision matrix in `.decisions/[name].json`.
- Use `matrix-reloaded` format for structured comparison.
- Do not run `matrix-reloaded` CLI commands from agent sessions; use project-provided matrix instructions/schema.
- Optional: add `.decisions/[name].md` for human-readable narrative context.
- Treat the JSON decision matrix as the authoritative record.

## User Profile (optional)

See `.agent-profile.md` (git-ignored) for interaction preferences. Create on project init or alignment.

## References

- Blueprint policy: `AGENT_BLUEPRINT.md`
- Commit attribution: `references/commit-attribution.md`
- User profile guidance: `references/user-profile.md`
- Example ready work unit: `references/work-unit-example.md`
- For roadmap conventions and work-unit lifecycle, see `roadmap/README.md`.
- For canonical roadmap state, see `roadmap/index.md`.

## Key Files

- `AGENT_BLUEPRINT.md` — shared agent policy
- `AGENTS.md` — project-specific agent rules (this file)
- `roadmap/index.md` — canonical roadmap state
- `roadmap/README.md` — roadmap system documentation
- `roadmap/_template.md` — work unit template
- `src/tech/jgood/gleanmo/db/queries.clj` — database reads
- `src/tech/jgood/gleanmo/db/mutations.clj` — database writes
- `src/tech/jgood/gleanmo/crud/forms/inputs.clj` — CRUD input rendering
- `src/tech/jgood/gleanmo/crud/forms/converters.clj` — form value conversion
- `src/tech/jgood/gleanmo/crud/views/formatting.clj` — list formatting

## Response Style

Before every user reply, apply `AGENT_BLUEPRINT.md` `[BP-WF-PROFILE]`.
