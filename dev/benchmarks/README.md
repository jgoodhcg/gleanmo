# Goals performance audit

`goals.clj` builds disposable in-memory XTDB nodes from deterministic synthetic records.
It does not load application configuration or access local or production application databases.
Fixture writes use Biff's test-node constructor; application queries and goal calculations run unchanged.

Run latency measurements from the repository root:

```sh
clj -J-Xmx3g \
  -J--enable-native-access=ALL-UNNAMED \
  -J--sun-misc-unsafe-memory-access=allow \
  -Sdeps '{:paths ["src" "resources" "dev"]}' \
  -M -m benchmarks.goals 9 1000 5000
```

Arguments are sample count followed by records per source per user for each scale.
There are eight sources, two users, and additional exercise sets and related entities.
Each user has 13 goals, covering every registered measurement.
Reading history is distributed across 100 books per user.
Dates span up to ten years, with 84-day source reads, annual dashboards, and ten-year dashboards.
The larger fixture contains 90,236 documents, excluding Biff's transaction function.
These are synthetic scale assumptions, not measured production counts.

The benchmark waits for XTDB attribute statistics before taking its first query snapshot.
Transaction indexing alone does not guarantee that planner statistics are ready.
A first query with missing statistics can cache a poor plan and distort subsequent measurements.

Each case records its first invocation, performs two warmups, then reports the median and sample p95.
With nine samples, the reported p95 is the maximum; it is not a reliable production tail-latency estimate.
The first invocation is not a cold-process measurement because preceding cases share the JVM and node.
Seeding, statistics waiting, and diagnostic instrumentation are outside the measured samples.
Correctness checks verify source counts, owner IDs, book scope, and dashboard goal counts.

The preloaded-goal cases replace only `goals-for-user`, preserving actual source queries and calculations.
Compare `dashboard-39-year` with `dashboard-13-year-preloaded` to isolate goal-count overhead.
The ten-year case also preloads goals; add the separately measured goal-list cost when interpreting a full request.
No browser rendering, HTTP, RocksDB, PostgreSQL, or network latency is measured.

Capture plans in a separate process:

```sh
env GOALS_BENCH_PLANS=1 clj -J-Xmx3g \
  -J--enable-native-access=ALL-UNNAMED \
  -J--sun-misc-unsafe-memory-access=allow \
  -J-Dorg.slf4j.simpleLogger.log.xtdb.query=debug \
  -Sdeps '{:paths ["src" "resources" "dev"]}' \
  -M -m benchmarks.goals 1 5000
```

Plan mode runs each case once and labels it in the query log.
Its timings include debug logging and must not replace the latency run.
Separate annual and ten-year diagnostic invocations report query shapes, row counts, timings, and relationship-schema extraction counts.
The September 2026 findings are recorded in `roadmap/081-goals-dashboard.md`.

# Workout screen audit

`workout.clj` seeds the same kind of disposable in-memory node with one user's workout history (400 exercises, 500 sessions × 8 sets × 3 lines), 40,000 unrelated documents created inside the exercise-memory window, and a smaller second user.
It calls the screen's own functions — exercise memory, exercise list, recent sessions, the rendered active-session view (shell and full) for a session with no lines, and the add-line fragment — so it measures what the page runs, not a copy of the queries.

```sh
clj -J-Xmx3g \
  -J--enable-native-access=ALL-UNNAMED \
  -J--sun-misc-unsafe-memory-access=allow \
  -Sdeps '{:paths ["src" "resources" "dev"]}' \
  -M -m benchmarks.workout 7
```

The argument is the sample count. It prints a fingerprint of the exercise memory first: a query change must leave that value unchanged.
Plans: add `WORKOUT_BENCH_PLANS=1` and `-J-Dorg.slf4j.simpleLogger.log.xtdb.query=debug`, as for goals.
Results and the November 2026 prod baseline are in `roadmap/105-slow-content-after-shell.md`.

# Slow content after the shell (roadmap/105)

`slow_content.clj` times goal-source reads, the goals dashboard, and (for ranking only) the home timeline against a **copy** of local dev storage, not synthetic data.
It opens a standalone RocksDB node at the directory you give it. Never point it at a checkout's live `storage/xtdb` while a dev server may start, and never at a JDBC topology.
In a worktree, copy the main checkout's storage first, and only when no process holds its lock (see `roadmap/039-local-dev-db-locking.md`):

```sh
lsof +D ../../gleanmo/storage/xtdb   # must print nothing
cp -R ../../gleanmo/storage/xtdb storage/xtdb
clj -J-Xmx3g \
  -J--enable-native-access=ALL-UNNAMED \
  -J--sun-misc-unsafe-memory-access=allow \
  -Sdeps '{:paths ["src" "resources" "dev"]}' \
  -M -m benchmarks.slow-content storage/xtdb 9
```

Arguments: storage directory, sample count, and an optional fixed `now` instant (default `2026-11-18T12:00:00Z`) so runs compare.
It measures the user with the most exercise lines. `BENCH_CASES=<regex>` runs only the cases whose printed label matches.
Each case prints the first call, the median wall and calling-thread CPU time, the max, the row count, and an order-insensitive fingerprint of the result: a query change must leave the fingerprint unchanged.
CPU time is the steadier number when the machine is busy.

For a before/after on the same data, put the pre-change `queries.clj` first on the classpath; the first output line says which one loaded:

```sh
mkdir -p /tmp/before/tech/jgood/gleanmo/db
git show HEAD:src/tech/jgood/gleanmo/db/queries.clj > /tmp/before/tech/jgood/gleanmo/db/queries.clj
clj ... -Sdeps '{:paths ["/tmp/before" "src" "resources" "dev"]}' -M -m benchmarks.slow-content storage/xtdb 9
```

Alternate before and after runs; a single pair is not enough on a loaded machine.
Results are in `roadmap/105-slow-content-after-shell.md`.

# Timeline task scan

`timeline.clj` builds a disposable in-memory node with synthetic task history,
recent unrelated writes, and two owners.
It measures the task scan and the merged activity read used by `/app/timeline`.
The optional argument sets the sample count, which defaults to nine.

```sh
clj -J-Xmx3g \
  -J--enable-native-access=ALL-UNNAMED \
  -J--sun-misc-unsafe-memory-access=allow \
  -Sdeps '{:paths ["src" "resources" "dev"]}' \
  -M -m benchmarks.timeline 9
```

For the baseline, put `queries.clj` from `240877e` first on the classpath
using the method above.
To capture plans, run separately with `TIMELINE_BENCH_PLANS=1` and
`-J-Dorg.slf4j.simpleLogger.log.xtdb.query=debug`.
Compare the ordered hashes and the page at the tied timestamp across runs.
Use calling-thread CPU time only for the task scan, because the merged read
scans on worker threads.
The fixture and results are in `roadmap/105-slow-content-after-shell.md`.
