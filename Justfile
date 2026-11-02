# Run `just` to see all commands

# e2e recipes target this worktree's dev server: BASE_URL wins, else PORT from
# config.env (the same key resources/config.edn reads), else 8080.
port := `sed -n 's/^PORT=["]*\([0-9]*\)["]*$/\1/p' config.env 2>/dev/null || true`
export BASE_URL := env("BASE_URL", "http://localhost:" + if port == "" { "8080" } else { port })

default:
    @just --list

# Standard entrypoints; existing Biff commands remain supported.
# The user starts servers. These recipes are not deployment commands.
dev:
    clj -M:dev dev

build:
    clj -M:dev uberjar

# Requires a built jar and an explicitly configured runtime environment.
start:
    java -XX:-OmitStackTraceInFastThrow -XX:+CrashOnOutOfMemoryError --enable-native-access=ALL-UNNAMED --sun-misc-unsafe-memory-access=allow -jar target/jar/app.jar

# Check formatting (non-destructive)
fmt-check:
    clj -M:cljfmt check src test dev

# Fix formatting
fmt-fix:
    clj -M:cljfmt fix src test dev

# Fast lint using standalone clj-kondo binary (no JVM startup)
# Usage: just lint-fast                    # lint all
# Usage: just lint-fast src/tech/jgood/gleanmo/foo.clj  # lint specific files
lint-fast *files:
    #!/usr/bin/env sh
    if [ -z "{{files}}" ]; then
        clj-kondo --lint src --lint test --lint dev --fail-level error
    else
        clj-kondo --lint {{files}} --fail-level error
    fi

# Run linter (via deps.edn, slower - uses JVM)
lint:
    clj -M:lint --lint src --lint test --lint dev --fail-level error

# Quick validation (format + lint) - RUN PERIODICALLY, NOT AFTER EVERY EDIT
check: fmt-check lint

# Run all tests
test:
    clj -M:dev test

# Full validation (format + lint + tests)
validate: check test

# Install e2e dependencies and browsers
e2e-install:
    cd e2e && npm install && npm run install-browsers

# Screenshot a page (requires dev server running)
# Usage: just e2e-screenshot /app/habits
e2e-screenshot path="/app":
    cd e2e && npm run screenshot -- {{path}}

# Screenshot full page
# Usage: just e2e-screenshot-full /app/habits
e2e-screenshot-full path="/app":
    cd e2e && npm run screenshot -- {{path}} --full

# Capture one tick of the visual timeline (all manifest routes, mobile + desktop).
# Writes timestamped dir + metadata.json under e2e/screenshots/series/.
# Usage: just e2e-shot-series
e2e-shot-series:
    cd e2e && npm run shot:series

# Run a UI flow
# Usage: just e2e-flow example
e2e-flow name="example":
    cd e2e && npm run flow -- {{name}}

# Run one e2e test by name (requires dev server)
# Usage: just e2e-test workout      # runs e2e/scripts/test-workout.ts
#
# With SCREENSHOT_PHASE set, that phase's earlier files for this test are
# deleted first, so the phase holds exactly one run and no stale shot can pose
# as a current one.
e2e-test name:
    #!/usr/bin/env bash
    set -euo pipefail
    cd e2e
    if [ -n "${SCREENSHOT_PHASE:-}" ]; then
        rm -f screenshots/"${SCREENSHOT_PHASE}-{{name}}-"*.png
    fi
    npm run test:{{name}}

# List before/after screenshots of one test that have no partner
# Usage: just e2e-screenshot-pairs goals
# Run it after the "after" phase. Every name should pair; an unpaired one is
# either a renamed screen (fix the name) or a screen added or retired by the
# change (say so when reporting the pair).
e2e-screenshot-pairs name:
    #!/usr/bin/env bash
    set -euo pipefail
    cd e2e/screenshots
    status=0
    for f in before-{{name}}-*.png after-{{name}}-*.png; do
        [ -e "$f" ] || continue
        phase="${f%%-*}"; rest="${f#*-}"
        other=$([ "$phase" = before ] && echo after || echo before)
        if [ ! -e "$other-$rest" ]; then
            echo "$phase only: $rest"
            status=1
        fi
    done
    [ "$status" = 0 ] && echo "All {{name}} screenshots pair."
    exit 0

# Run every e2e/scripts/test-*.ts, the same set CI runs (requires dev server)
e2e-test-all:
    #!/usr/bin/env bash
    set -euo pipefail
    cd e2e
    for file in scripts/test-*.ts; do
        script="test:$(basename "$file" .ts | cut -c6-)"
        echo "── $script"
        npm run --silent "$script"
    done

# Run Today page reorder test
e2e-test-reorder:
    cd e2e && npm run test:today-reorder

# Run Today page toggle test
e2e-test-today-toggle:
    cd e2e && npm run test:today-toggle

# Run Today page quick add test
e2e-test-today-quick-add:
    cd e2e && npm run test:today-quick-add

# Run Focus page Today filter test
e2e-test-today-filter:
    cd e2e && npm run test:today-filter

# Run canceled-state behavior test (Focus + Today)
e2e-test-today-canceled:
    cd e2e && npm run test:today-canceled

# Run Today page mobile redesign test
e2e-test-today-mobile:
    cd e2e && npm run test:today-mobile

# Run timer overlap metrics test
e2e-test-timer-overlap:
    cd e2e && npm run test:timer-overlap

# Run one-tap timer start test
e2e-test-timer-start:
    cd e2e && npm run test:timer-start

# Run unified timer workspace test
e2e-test-timers-workspace:
    cd e2e && npm run test:timers-workspace

e2e-test-inline-create:
    cd e2e && npm run test:inline-create

# Run the compact workout lifecycle test
e2e-test-workout:
    cd e2e && npm run test:workout

# Run reading CRUD test
e2e-test-reading-crud:
    cd e2e && npm run test:reading-crud

# Run reading timer test
e2e-test-reading-timer:
    cd e2e && npm run test:reading-timer

# Run timer stop (End Session) test
e2e-test-timer-stop:
    cd e2e && npm run test:timer-stop
