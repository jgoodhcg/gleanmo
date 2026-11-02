(ns benchmarks.workout
  "Isolated synthetic workout-screen benchmark. Never opens the application
   database. See dev/benchmarks/README.md for how to run it."
  (:require
   [com.biffweb :as biff]
   [rum.core :as rum]
   [tech.jgood.gleanmo.app.workout :as workout]
   [tech.jgood.gleanmo.schema.meta :as sm]
   [xtdb.api :as xt])
  (:import
   [java.time Instant]
   [java.util UUID]))

(def ^:private now (Instant/now))
(def ^:private plan-only? (= "1" (System/getenv "WORKOUT_BENCH_PLANS")))

(defn- id [& parts]
  (UUID/nameUUIDFromBytes (.getBytes (pr-str parts) "UTF-8")))

(defn- ago [seconds] (.minusSeconds now (long seconds)))

(defn- doc [owner entity key created attrs]
  (merge {:xt/id (id owner entity key) :user/id owner ::sm/type entity
          ::sm/created-at created}
         attrs))

(defn- fixtures
  "One user's workout history plus unrelated recent documents.

   `other` documents are all created inside the exercise-memory window, the
   shape a bulk import leaves behind: it is what makes a scan over the shared
   `created-at` attribute expensive while touching no exercise data."
  [owner {:keys [exercises sessions sets-per-session lines-per-set other]}]
  (let [day       86400
        ex-ids    (mapv #(id owner :exercise %) (range exercises))
        exercise  (for [i (range exercises)]
                    (doc owner :exercise i (ago (* 900 day))
                         {:exercise/label (str "Exercise " i)}))
        workout
        (for [s     (range sessions)
              :let  [;; one session every other day, newest first
                     begin (ago (+ 3600 (* 2 day s)))
                     sess  (doc owner :exercise-session s begin
                                {:exercise-session/beginning begin
                                 :exercise-session/end (.plusSeconds begin 3600)
                                 :exercise-session/location "Gym"})]
              :let  [sets (for [k (range sets-per-session)
                                :let [b (.plusSeconds begin (* 300 k))]]
                            (doc owner :exercise-set [s k] b
                                 {:exercise-set/session-id (:xt/id sess)
                                  :exercise-set/beginning b
                                  :exercise-set/end (.plusSeconds b 60)}))]
              d     (concat
                     [sess]
                     sets
                     (for [ex-set sets
                           l      (range lines-per-set)
                           :let   [k (hash [s (:xt/id ex-set) l])]]
                       (doc owner :exercise-line [(:xt/id ex-set) l]
                            (:exercise-set/end ex-set)
                            {:exercise-line/set-id (:xt/id ex-set)
                             :exercise-line/exercise-id (nth ex-ids (mod k exercises))
                             :exercise-line/reps 10
                             :exercise-line/weight 50
                             :exercise-line/weight-unit :lbs})))]
          d)
        unrelated (for [i (range other)
                        :let [at (ago (mod (* 7919 i) (* 100 day)))]]
                    (doc owner :habit-log i at {:habit-log/timestamp at
                                                :habit-log/habit-ids #{}}))]
    (vec (concat exercise workout unrelated))))

(defn- open-session-docs
  "A session started a moment ago, with no sets: the screen right after
   pressing Start session."
  [owner]
  (let [begin (ago 5)]
    [(doc owner :exercise-session :open begin
          {:exercise-session/beginning begin
           :exercise-session/running true})]))

(defn- timed [f]
  (let [start (System/nanoTime) result (f)]
    {:ms (/ (- (System/nanoTime) start) 1e6) :result result}))

(defn- measure [label repetitions f]
  (when plan-only? (binding [*out* *err*] (prn {:plan-case label})))
  (let [repetitions (if plan-only? 1 repetitions)
        first-run   (timed f)]
    (dotimes [_ (if plan-only? 0 2)] (f))
    (let [samples (if plan-only? [(:ms first-run)]
                      (sort (repeatedly repetitions #(:ms (timed f)))))
          result  {:case      label
                   :first-ms  (:ms first-run)
                   :median-ms (nth samples (quot repetitions 2))
                   :max-ms    (last samples)
                   :samples   repetitions}]
      (prn result)
      (flush)
      result)))

(defn- ensure! [condition data]
  (when-not condition (throw (ex-info "Benchmark correctness check failed" data))))

(defn- await-statistics! [node document-count]
  ;; XTDB updates planner statistics asynchronously after indexing; a query
  ;; planned before they exist can cache a poor plan.
  (loop [attempt 0]
    (let [stats (xt/attribute-stats node)]
      (if (>= (get stats :xt/id 0) document-count)
        stats
        (if (< attempt 600)
          (do (Thread/sleep 100) (recur (inc attempt)))
          (throw (ex-info "Timed out waiting for fixture statistics"
                          {:expected document-count})))))))

(def ^:private scale
  {:exercises 400 :sessions 500 :sets-per-session 8 :lines-per-set 3
   :other 40000})

(defn- run [repetitions]
  (let [owner   (id :owner)
        foreign (id :foreign)
        docs    (-> (fixtures owner scale)
                    (into (fixtures foreign (assoc scale :sessions 100 :other 5000)))
                    (into (open-session-docs owner)))]
    (prn {:phase :seeding :documents (count docs) :scale scale})
    (flush)
    (with-open [node (biff/test-xtdb-node docs)]
      (await-statistics! node (inc (count docs)))
      (let [db      (xt/db node)
            ctx     {:biff/db db :biff.xtdb/node node :session {:uid owner}
                     :params {}
                     :user/settings {:show-sensitive false :show-archived false}}
            session (#'workout/open-session ctx)
            a-set   (id owner :exercise-set [0 0])]
        (ensure! (= (id owner :exercise-session :open) (:xt/id session))
                 {:open-session (:xt/id session)})
        ;; The fingerprint must match across implementations: the memory is
        ;; behavior, not just cost.
        (let [m (#'workout/exercise-memory ctx)]
          (prn {:memory-exercises (count (:by-exercise m))
                :memory-fingerprint (hash m)}))
        (measure :exercise-memory repetitions
                 #(let [m (#'workout/exercise-memory ctx)]
                    (ensure! (seq (:by-exercise m)) {:memory m})
                    m))
        (measure :exercise-list repetitions
                 #(let [xs (#'workout/exercises-for-user ctx)]
                    (ensure! (= 400 (count xs)) {:exercises (count xs)})
                    xs))
        (measure :recent-sessions repetitions
                 #(rum/render-static-markup (#'workout/recent-sessions ctx)))
        (measure :active-shell-fresh-session repetitions
                 #(rum/render-static-markup
                   (#'workout/active-session-view ctx session false)))
        (measure :active-full-fresh-session repetitions
                 #(rum/render-static-markup
                   (#'workout/active-session-view ctx session true)))
        (measure :new-line-fragment repetitions
                 #(workout/new-line-fragment
                   (assoc ctx :path-params {:id (str a-set)})))))))

(defn -main
  "Run the workout benchmark; the optional arg is the sample count."
  [& args]
  (try
    (run (if (seq args) (parse-long (first args)) 9))
    (finally (shutdown-agents))))
