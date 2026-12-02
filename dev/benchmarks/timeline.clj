(ns benchmarks.timeline
  "Measure the timeline query on a disposable in-memory XTDB node."
  (:require
   [com.biffweb :as biff]
   [tech.jgood.gleanmo.app.overview :as overview]
   [tech.jgood.gleanmo.db.queries :as queries]
   [tech.jgood.gleanmo.schema.meta :as sm]
   [tick.core :as t]
   [xtdb.api :as xt])
  (:import
   [java.lang.management ManagementFactory]
   [java.time Instant LocalDate]
   [java.util UUID]))

(def ^:private now (Instant/parse "2026-12-02T12:00:00Z"))
(def ^:private settings {:show-sensitive false :show-archived false})
(def ^:private plan-only? (= "1" (System/getenv "TIMELINE_BENCH_PLANS")))
(def ^:private thread-mx (ManagementFactory/getThreadMXBean))

(defn- id [& parts]
  (UUID/nameUUIDFromBytes (.getBytes (pr-str parts) "UTF-8")))

(defn- ago [days]
  (.minusSeconds now (* 86400 (long days))))

(defn- doc [owner entity key at attrs]
  (merge {:xt/id (id owner entity key) :user/id owner ::sm/type entity
          ::sm/created-at at}
         attrs))

(defn- task [owner key at attrs]
  (doc owner :task key at (merge {:task/label (str key) :task/state :inbox} attrs)))

(defn- history [owner unrelated old-tasks recent-tasks]
  (concat
   (for [i (range unrelated)]
     (doc owner (nth [:exercise-line :exercise-set :nutrition-day] (mod i 3)) i
          (.plusSeconds (ago 90) (mod (* 7919 i) (* 90 86400))) {}))
   (for [i (range old-tasks)]
     (task owner [:old i] (.minusSeconds (ago 91) (* 7200 i)) {}))
   (for [i (range recent-tasks)]
     (task owner [:recent i] (.plusSeconds (ago 89) (* 60000 i)) {}))
   (for [i (range 100)
         :let [at (.minusSeconds now (+ 12000 (* 63000 i)))]]
     (doc owner :habit-log i at {:habit-log/timestamp at}))))

(defn- edge-tasks [owner]
  (let [project (doc owner :project :sensitive (ago 200) {:project/sensitive true})]
    [project
     (task owner :boundary (ago 90) {})
     (task owner :finished-today (ago 91) {:task/state :done :task/done-at now})
     (task owner :due-today (ago 91) {:task/due-on (LocalDate/parse "2026-12-02")})
     (task owner :future (ago -1) {})
     (task owner :sensitive (ago 0) {:task/sensitive true})
     (task owner :sensitive-project (ago 0) {:task/project-id (:xt/id project)})
     (task owner :deleted (ago 0) {::sm/deleted-at now})
     (task owner :tie-a (ago 1) {})
     (task owner :tie-b (ago 1) {})
     (task owner :tie-c (ago 1) {})]))

(defn- await-statistics! [node document-count]
  ;; Planner statistics update asynchronously after the transaction indexes.
  (loop [attempt 0]
    (let [stats (xt/attribute-stats node)]
      (cond
        (>= (get stats :xt/id 0) document-count) stats
        (< attempt 600) (do (Thread/sleep 100) (recur (inc attempt)))
        :else (throw (ex-info "Timed out waiting for fixture statistics"
                              {:expected document-count :stats stats}))))))

(defn- timed [f]
  (let [cpu    (.getCurrentThreadCpuTime thread-mx)
        start  (System/nanoTime)
        result (f)]
    {:ms     (/ (- (System/nanoTime) start) 1e6)
     :cpu-ms (/ (- (.getCurrentThreadCpuTime thread-mx) cpu) 1e6)
     :result result}))

(defn- measure [label repetitions f]
  (when plan-only?
    (binding [*out* *err*] (prn {:plan-case label})))
  (let [first-run (timed f)]
    (dotimes [_ (if plan-only? 0 2)] (f))
    (let [runs   (if plan-only? [first-run] (repeatedly repetitions #(timed f)))
          median (fn [k] (nth (sort (map k runs)) (quot (count runs) 2)))
          result (:result first-run)]
      (prn {:case          label
            :first-ms      (:ms first-run)
            :median-ms     (median :ms)
            :median-cpu-ms (median :cpu-ms)
            :max-ms        (apply max (map :ms runs))
            :rows          (count result)
            :ordered-hash  (hash result)})
      (flush))))

(defn- check-results! [activity owner other options]
  (let [task-id #(id owner :task %)
        ;; Pull past the normal sample to check the entire window and its edges.
        all-options (assoc options :limit 1300)
        visible (activity owner all-options)
        ids     (set (map :xt/id visible))
        shown   (activity owner (assoc all-options :user-settings
                                       {:show-sensitive true :show-archived true}))
        shown-ids (set (map :xt/id shown))
        page-options (assoc options :entity-types ["task"] :full-since nil
                            :max-pull 5 :user-settings {:show-sensitive true})
        page (activity owner page-options)
        foreign (activity other all-options)]
    (when-not (and (every? #(= owner (:user/id %)) shown)
                   (every? #(= other (:user/id %)) foreign)
                   (= 224 (count visible))
                   (= 226 (count shown))
                   (= 130 (count foreign))
                   (ids (task-id :boundary))
                   (not-any? #(ids (task-id %))
                             [:finished-today :due-today :future :deleted
                              :sensitive :sensitive-project])
                   (every? #(shown-ids (task-id %)) [:sensitive :sensitive-project])
                   (= 4 (count page))) ; deleted consumes a slot before filtering
      (throw (ex-info "Timeline results do not match the fixture"
                      {:visible (count visible) :shown (count shown)
                       :foreign (count foreign) :page (count page)})))
    (prn {:comparison :ordered-documents
          :visible (hash visible) :shown (hash shown) :foreign (hash foreign)
          :page-at-tie (mapv :task/label page)
          :empty (activity owner (assoc options :since (ago -2)))})))

(defn -main
  "Run the synthetic timeline benchmark. The optional arg is the sample count."
  [& [samples]]
  (let [repetitions (if samples (parse-long samples) 9)
        owner (id :owner)
        other (id :other)
        docs  (into [] cat [(history owner 40000 6000 120)
                            (history other 10000 1500 30)
                            (edge-tasks owner)])]
    (try
      (prn {:phase :seeding :documents (count docs) :now (str now)})
      (flush)
      (with-open [node (biff/test-xtdb-node docs)]
        (let [stats (await-statistics! node (inc (count docs)))
              db    (xt/db node)
              opts  {:entity-types  overview/recent-activity-types
                     :order-keys    overview/recent-activity-order-keys
                     :since         (ago 90)
                     :full-since    (ago 8)
                     :limit         60
                     :user-settings settings}
              activity #(queries/recent-activity-across-types db %1 %2)]
          (prn (select-keys stats [::sm/created-at :task/label :task/done-at
                                   :task/due-on :task/focus-date]))
          (t/with-clock (t/clock now)
            (measure :task-window repetitions
                     #(vec (queries/windowed-scan db owner :task ::sm/created-at (ago 90))))
            (measure :merged-activity repetitions #(activity owner opts))
            (when-not plan-only? (check-results! activity owner other opts)))))
      (finally (shutdown-agents)))))
