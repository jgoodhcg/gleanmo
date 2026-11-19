(ns benchmarks.slow-content
  "Goal-source and deferred-region timings against a COPY of local dev
   storage (roadmap/105). See dev/benchmarks/README.md for how to run it.

   Opens a standalone RocksDB node at the directory given, which must be a
   copy no other process uses — never the main checkout's live
   `storage/xtdb`, and never a JDBC/production topology. Only reads queries;
   opening the node may let XTDB finish indexing into the copy."
  (:require
   [com.biffweb.impl.xtdb :as biff-xtdb]
   [tech.jgood.gleanmo.app.overview :as overview]
   [tech.jgood.gleanmo.db.queries :as queries]
   [tech.jgood.gleanmo.goals.dashboard :as dashboard]
   [xtdb.api :as xt])
  (:import
   [java.time Duration Instant]))

(def ^:private settings {:show-sensitive false :show-archived false})

(def ^:private sources
  [:exercise-line :exercise-session :boulder-attempt :boulder-session
   :reading-log :project-log :meditation-log :habit-log])

(def ^:private case-filter
  "Regex over the printed case label; only matching cases run."
  (re-pattern (or (System/getenv "BENCH_CASES") ".")))

(def ^:private thread-mx (java.lang.management.ManagementFactory/getThreadMXBean))

(defn- timed
  "Wall and calling-thread CPU time. CPU time is the steadier number on a
   loaded machine; the queries here run on the calling thread."
  [f]
  (let [cpu (.getCurrentThreadCpuTime thread-mx)
        start (System/nanoTime)
        result (f)]
    {:ms     (/ (- (System/nanoTime) start) 1e6)
     :cpu-ms (/ (- (.getCurrentThreadCpuTime thread-mx) cpu) 1e6)
     :result result}))

(defn- fingerprint
  "Order-insensitive hash of a result, so before and after can be compared."
  [result]
  (hash (if (sequential? result) (frequencies result) result)))

(defn- measure [label repetitions f]
  (when (re-find case-filter (pr-str label))
    (let [first-run (timed f)]
      (dotimes [_ 2] (f))
      (let [runs    (vec (repeatedly repetitions #(timed f)))
            median  #(Math/round (double (nth (vec (sort (map % runs))) (quot repetitions 2))))
            r       (:result first-run)]
        (prn {:case          label
              :first-ms      (Math/round (double (:ms first-run)))
              :median-ms     (median :ms)
              :median-cpu-ms (median :cpu-ms)
              :max-ms        (Math/round (double (apply max (map :ms runs))))
              :rows          (when (sequential? r) (count r))
              :fingerprint   (fingerprint r)})
        (flush)))))

(defn- busiest-user
  "The user with the most exercise lines: the densest goal source."
  [db]
  (ffirst (xt/q db '{:find     [?u (count ?e)]
                     :where    [[?e :exercise-line/set-id] [?e :user/id ?u]]
                     :order-by [[(count ?e) :desc]]
                     :limit    1})))

(defn -main
  "Args: storage dir, repetitions, `now` instant (fixed so runs compare)."
  [& [dir repetitions now]]
  (try
    (with-open [node (biff-xtdb/start-node {:topology :standalone
                                            :dir      (or dir "storage/xtdb")})]
      (let [repetitions (or (some-> repetitions parse-long) 7)
            now         (Instant/parse (or now "2026-11-18T12:00:00Z"))
            db          (xt/db node)
            user        (busiest-user db)
            ago         #(.minus now (Duration/ofDays %))]
        (prn {:documents (get (xt/attribute-stats node) :xt/id) :now now
              ;; Which queries.clj is loaded: this file is also run with the
              ;; pre-change copy first on the classpath for the "before" side.
              :queries   (if (ns-resolve 'tech.jgood.gleanmo.db.queries 'with-ancestors)
                           :after-2026-11-18 :before-2026-11-18)})
        ;; Goal sources: 84 days is the activity strip, 365 the suggestion's
        ;; history, 1825 a long-running goal's period.
        (doseq [days [84 365 1825] source sources]
          (measure [:goal-source source days] repetitions
                   #(queries/goal-source-records
                     db user {:source source :since (ago days) :until now
                              :overlap? true :user-settings settings})))
        (measure [:goal-source :exercise-line 365 :no-overlap] repetitions
                 #(queries/goal-source-records
                   db user {:source :exercise-line :since (ago 365) :until now
                            :user-settings settings}))
        (measure [:goals-dashboard] repetitions
                 #(let [d (dashboard/dashboard db user {:now now :user-settings settings})]
                    ;; `:now` and goal maps are stable; the computed entries
                    ;; are what a query change must not alter.
                    (mapv (juxt (comp :xt/id :goal) :progress :history :weeks
                                :recent :comparison :book-progress)
                          (:active d))))
        ;; Home timeline (not changed tonight): for the ranking only.
        (measure [:home-timeline] repetitions
                 #(queries/recent-activity-across-types
                   db user {:entity-types  overview/recent-activity-types
                            :order-keys    overview/recent-activity-order-keys
                            :since         (ago 90)
                            :full-since    (ago 8)
                            :limit         60
                            :user-settings settings}))
        (measure [:home-task-window-scan] repetitions
                 #(vec (queries/windowed-scan
                        db user :task
                        :tech.jgood.gleanmo.schema.meta/created-at (ago 90))))
        (measure [:active-timers] repetitions
                 #(queries/active-timers-for-user
                   db user :exercise-session :exercise-session/beginning
                   :exercise-session/end :user-settings settings))))
    (finally (shutdown-agents))))
