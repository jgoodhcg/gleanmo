(ns tech.jgood.gleanmo.test.goals.dashboard-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [clojure.string :as str]
   [rum.core :as rum]
   [tech.jgood.gleanmo.app.goals :as goals-page]
   [com.biffweb :refer [test-xtdb-node]]
   [tech.jgood.gleanmo :as main]
   [tech.jgood.gleanmo.db.mutations :as mutations]
   [tech.jgood.gleanmo.db.queries :as queries]
   [tech.jgood.gleanmo.goals.dashboard :as dashboard]
   [tech.jgood.gleanmo.goals.calc :as calc]
   [tech.jgood.gleanmo.goals.registry :as registry]
   [xtdb.api :as xt])
  (:import
   [java.time LocalDate LocalDateTime ZoneId]))

(def ^:private utc (ZoneId/of "UTC"))

(defn- at [s] (.toInstant (.atZone (LocalDateTime/parse s) utc)))

(defn- ctx [node]
  {:biff.xtdb/node  node
   :biff/db         (xt/db node)
   :biff/malli-opts #'main/malli-opts})

(defn- create! [node entity-key data]
  (mutations/create-entity! (ctx node) {:entity-key entity-key :data data}))

(def ^:private visible {:show-sensitive false :show-archived false})

(deftest goal-source-records-test
  (with-open [node (test-xtdb-node [])]
    (let [user      (random-uuid)
          other     (random-uuid)
          project   (create! node :project {:user/id user :project/label "Mine"})
          secret    (create! node :project {:user/id user :project/label "Secret"
                                            :project/sensitive true})
          theirs    (create! node :project {:user/id other :project/label "Theirs"})
          plog      (fn [owner p b e]
                      (create! node :project-log
                               {:user/id owner :project-log/project-id p
                                :project-log/beginning (at b) :project-log/end (at e)
                                :project-log/time-zone "UTC"}))
          kept      (plog user project "2026-07-02T10:00" "2026-07-02T11:00")
          _         (plog user secret "2026-07-02T12:00" "2026-07-02T13:00")
          _         (plog user theirs "2026-07-02T10:00" "2026-07-02T11:00")
          _         (plog other theirs "2026-07-02T10:00" "2026-07-02T11:00")
          _         (plog user project "2026-06-01T10:00" "2026-06-01T11:00")
          deleted   (plog user project "2026-07-03T10:00" "2026-07-03T11:00")
          _         (mutations/soft-delete-entity! (ctx node) {:entity-key :project-log
                                                               :entity-id deleted})
          request   {:source :project-log :since (at "2026-07-01T00:00")
                     :until (at "2026-08-01T00:00") :user-settings visible}
          records   (queries/goal-source-records (xt/db node) user request)]
      (testing "owner, window, deletion, and related-entity visibility"
        (is (= [kept] (mapv :id records)))
        (is (= #{project} (:relations (first records))))
        (is (false? (:open? (first records)))))
      (testing "sensitive parents appear when the user shows them"
        (is (= 2 (count (queries/goal-source-records
                         (xt/db node) user
                         (assoc request :user-settings
                                {:show-sensitive true :show-archived false}))))))
      (testing "relation scope"
        (is (empty? (queries/goal-source-records
                     (xt/db node) user (assoc request :relation-ids #{theirs}))))))))

(deftest exercise-line-records-test
  (with-open [node (test-xtdb-node [])]
    (let [user     (random-uuid)
          exercise (create! node :exercise {:user/id user :exercise/label "Pull-up"})
          other-ex (create! node :exercise {:user/id user :exercise/label "Squat"})
          session  (create! node :exercise-session
                            {:user/id user
                             :exercise-session/beginning (at "2026-07-02T09:00")})
          in-set   (create! node :exercise-set
                            {:user/id user :exercise-set/session-id session
                             :exercise-set/beginning (at "2026-07-02T09:05")})
          old-set  (create! node :exercise-set
                            {:user/id user :exercise-set/session-id session
                             :exercise-set/beginning (at "2026-06-02T09:05")})
          line     (fn [s ex reps]
                     (create! node :exercise-line
                              {:user/id user :exercise-line/set-id s
                               :exercise-line/exercise-id ex :exercise-line/reps reps}))
          kept     (line in-set exercise 10)
          _        (line in-set other-ex 5)
          _        (line old-set exercise 8)
          records  (queries/goal-source-records
                    (xt/db node) user
                    {:source :exercise-line :since (at "2026-07-01T00:00")
                     :until (at "2026-08-01T00:00") :relation-ids #{exercise}
                     :user-settings visible})]
      (is (= [kept] (mapv :id records)))
      (is (= (at "2026-07-02T09:05") (:at (first records))) "dated by the parent set")
      (is (= 10 (:reps (first records)))))))

(deftest dashboard-test
  (with-open [node (test-xtdb-node [])]
    (let [user  (random-uuid)
          book  (create! node :book {:user/id user :book/title "Odyssey"
                                     :book/total-pages 300})
          base  {:user/id user :goal/time-zone "UTC"
                 :goal/starts-on (LocalDate/parse "2026-07-01")}
          _     (create! node :goal (merge base {:goal/label "Reading"
                                                 :goal/source :reading-log
                                                 :goal/measure :duration
                                                 :goal/aggregation :total
                                                 :goal/target 36000.0
                                                 :goal/timing :open-ended}))
          _     (create! node :goal (merge base {:goal/label "Finish"
                                                 :goal/source :reading-log
                                                 :goal/measure :book-completion
                                                 :goal/aggregation :completion
                                                 :goal/timing :open-ended
                                                 :goal/book-ids #{book}}))
          _     (create! node :goal (merge base {:goal/label "Old"
                                                 :goal/source :habit-log
                                                 :goal/measure :records
                                                 :goal/aggregation :total
                                                 :goal/target 10
                                                 :goal/timing :open-ended
                                                 :goal/archived true}))
          _     (create! node :reading-log
                         {:user/id user :reading-log/book-id book
                          :reading-log/beginning (at "2026-07-02T10:00")
                          :reading-log/end (at "2026-07-02T11:00")
                          :reading-log/time-zone "UTC"
                          :reading-log/end-page 120
                          :reading-log/finished? true})
          data  (dashboard/dashboard (xt/db node) user
                                     {:now (at "2026-07-10T12:00")
                                      :user-settings visible})
          by-label (into {} (map (juxt (comp :goal/label :goal) identity))
                         (:active data))]
      (is (= #{"Reading" "Finish"} (set (keys by-label))))
      (is (= ["Old"] (mapv :goal/label (:archived data))))
      (is (= 3600.0 (get-in by-label ["Reading" :progress :logged])))
      (is (= (LocalDate/parse "2026-07-02")
             (get-in by-label ["Finish" :book-progress :completion :date])))
      (is (= 120 (get-in by-label ["Finish" :book-progress :measures :pages
                                   :latest :value])))
      (is (= 84 (count (get-in by-label ["Reading" :history])))))))

(deftest source-ancestry-test
  (with-open [node (test-xtdb-node [])]
    (let [user (random-uuid) foreign (random-uuid)
          exercise (create! node :exercise {:user/id user :exercise/label "Hold"})
          session (create! node :exercise-session
                           {:user/id user :exercise-session/beginning (at "2026-07-02T09:00")})
          set-id (create! node :exercise-set
                          {:user/id user :exercise-set/session-id session
                           :exercise-set/beginning (at "2026-07-02T09:00")})
          line #(create! node :exercise-line
                         {:user/id % :exercise-line/exercise-id exercise
                          :exercise-line/set-id set-id :exercise-line/reps 10})
          kept (line user)
          _ (line foreign)
          request {:source :exercise-line :since (at "2026-07-01T00:00")
                   :until (at "2026-07-05T00:00") :user-settings visible}
          read! #(queries/goal-source-records (xt/db node) user request)]
      (is (= [kept] (mapv :id (read!))))
      (mutations/update-entity! (ctx node)
                                {:entity-key :exercise-session :entity-id session
                                 :data {:user/id foreign}})
      (is (empty? (read!)) "foreign session ancestry is excluded")
      (mutations/update-entity! (ctx node)
                                {:entity-key :exercise-session :entity-id session
                                 :data {:user/id user}})
      (mutations/soft-delete-entity! (ctx node)
                                     {:entity-key :exercise-session :entity-id session})
      (is (empty? (read!)) "deleted session ancestry is excluded"))))

(deftest measured-values-and-shared-ancestors-test
  ;; Measured values come from the pulled documents, and the line pass reuses
  ;; the set pass's ancestors (roadmap/105, 2026-11-18). Each row must still
  ;; be judged by its own ancestry.
  (with-open [node (test-xtdb-node [])]
    (let [user     (random-uuid)
          live     (create! node :exercise {:user/id user :exercise/label "Row"})
          gone     (create! node :exercise {:user/id user :exercise/label "Gone"})
          session  (create! node :exercise-session
                            {:user/id user :exercise-session/beginning (at "2026-07-02T09:00")})
          set-id   (create! node :exercise-set
                            {:user/id user :exercise-set/session-id session
                             :exercise-set/beginning (at "2026-07-02T09:05")})
          line     (fn [ex data]
                     (create! node :exercise-line
                              (merge {:user/id user :exercise-line/set-id set-id
                                      :exercise-line/exercise-id ex}
                                     data)))
          full     (line live {:exercise-line/reps 5 :exercise-line/weight 20.5
                               :exercise-line/weight-unit :kg
                               :exercise-line/duration-seconds 30})
          bare     (line live {:exercise-line/reps 8})
          _        (line gone {:exercise-line/reps 3})
          _        (mutations/soft-delete-entity! (ctx node) {:entity-key :exercise
                                                              :entity-id gone})
          problem  (create! node :boulder-problem {:user/id user :boulder-problem/gym "Gym"
                                                   :boulder-problem/difficulty "Easy"})
          bsession (create! node :boulder-session
                            {:user/id user :boulder-session/gym "Gym"
                             :boulder-session/beginning (at "2026-07-02T18:00")})
          attempt  (fn [b e n]
                     (create! node :boulder-attempt
                              (cond-> {:user/id user :boulder-attempt/session-id bsession
                                       :boulder-attempt/problem-id problem
                                       :boulder-attempt/sent false
                                       :boulder-attempt/beginning (at b)
                                       :boulder-attempt/attempts n}
                                e (assoc :boulder-attempt/end (at e)))))
          closed   (attempt "2026-07-02T18:05" "2026-07-02T18:06" 3)
          open     (attempt "2026-07-02T18:10" nil 1)
          window   {:since (at "2026-07-01T00:00") :until (at "2026-07-05T00:00")
                    :user-settings visible}
          by-id    #(into {} (map (juxt :id identity)) %)
          lines    (by-id (queries/goal-source-records
                           (xt/db node) user (assoc window :source :exercise-line)))
          attempts (by-id (queries/goal-source-records
                           (xt/db node) user (assoc window :source :boulder-attempt)))]
      (testing "lines sharing a set keep their own ancestry"
        (is (= #{full bare} (set (keys lines))) "the deleted exercise hides only its line"))
      (testing "line values are the document's"
        (is (= {:reps 5 :weight 20.5 :weight-unit :kg :duration 30
                :at (at "2026-07-02T09:05") :relations #{live}}
               (dissoc (get lines full) :id)))
        (is (= [8 nil nil nil]
               ((juxt :reps :weight :weight-unit :duration) (get lines bare)))))
      (testing "interval end and extra attributes are the document's"
        (is (= {:end (at "2026-07-02T18:06") :open? false :attempts 3}
               (select-keys (get attempts closed) [:end :open? :attempts])))
        (is (= {:end nil :open? true :attempts 1}
               (select-keys (get attempts open) [:end :open? :attempts])))))))

(deftest deleted-parent-and-long-overlap-test
  (with-open [node (test-xtdb-node [])]
    (let [user (random-uuid)
          project (create! node :project {:user/id user :project/label "Long"})
          _ (create! node :project-log
                     {:user/id user :project-log/project-id project
                      :project-log/beginning (at "2026-06-01T00:00")
                      :project-log/end (at "2026-07-02T01:00")
                      :project-log/time-zone "UTC"})
          request {:source :project-log :since (at "2026-07-01T00:00")
                   :until (at "2026-07-03T00:00") :overlap? true :user-settings visible}
          records (queries/goal-source-records (xt/db node) user request)
          g {:goal/timing :dated :goal/starts-on (LocalDate/parse "2026-07-01")
             :goal/ends-on (LocalDate/parse "2026-07-02") :goal/time-zone "UTC"
             :goal/target 100000.0}
          m (registry/measurement {:goal/source :project-log :goal/measure :duration
                                   :goal/aggregation :total})]
      (is (= 90000.0 (:logged (calc/numeric-progress g m records (LocalDate/parse "2026-07-03")))))
      (mutations/soft-delete-entity! (ctx node) {:entity-key :project :entity-id project})
      (is (empty? (queries/goal-source-records (xt/db node) user request))))))

(deftest book-location-visibility-test
  (with-open [node (test-xtdb-node [])]
    (let [user (random-uuid)
          book (create! node :book {:user/id user :book/title "Book"})
          location (create! node :location {:user/id user :location/label "Private"
                                            :location/sensitive true})
          _ (create! node :reading-log
                     {:user/id user :reading-log/book-id book :reading-log/location-id location
                      :reading-log/beginning (at "2026-07-02T09:00")
                      :reading-log/end (at "2026-07-02T10:00")
                      :reading-log/time-zone "UTC" :reading-log/finished? true
                      :reading-log/end-page 100})]
      (is (empty? (queries/reading-logs-for-book (xt/db node) user book visible)))
      (is (= 1 (count (queries/reading-logs-for-book
                       (xt/db node) user book (assoc visible :show-sensitive true)))))
      (mutations/update-entity! (ctx node)
                                {:entity-key :location :entity-id location
                                 :data {:location/sensitive false :location/archived true}})
      (is (empty? (queries/reading-logs-for-book (xt/db node) user book visible))))))

(deftest local-clock-and-bounded-requests-test
  (let [base {:goal/source :habit-log :goal/measure :records :goal/aggregation :total
              :goal/target 10 :goal/timing :weekly :goal/starts-on (LocalDate/parse "2020-01-01")}
        goals [(assoc base :xt/id (random-uuid) :goal/time-zone "Asia/Tokyo")
               (assoc base :xt/id (random-uuid) :goal/time-zone "America/Los_Angeles")]
        requests (atom [])
        data (with-redefs [queries/goals-for-user (fn [& _] goals)
                           queries/fetch-entities-by-ids (fn [& _] [])
                           queries/goal-source-records (fn [_ _ request]
                                                         (swap! requests conj request) [])]
               (dashboard/dashboard nil (random-uuid)
                                    {:now (at "2026-09-14T01:00") :user-settings visible}))
        dates (into {} (map (juxt #(get-in % [:goal :goal/time-zone]) :cutoff-date)) (:active data))]
    (is (= (LocalDate/parse "2026-09-14") (dates "Asia/Tokyo")))
    (is (= (LocalDate/parse "2026-09-13") (dates "America/Los_Angeles")))
    (is (every? #(pos? (compare (:since %) (at "2026-06-01T00:00"))) @requests)))
  (let [g {:goal/timing :dated :goal/time-zone "UTC"
           :goal/starts-on (LocalDate/parse "2020-01-01")
           :goal/ends-on (LocalDate/parse "2020-01-31")}
        requests (dashboard/source-requests
                  [{:goal g :measurement {:source :habit-log}
                    :now (at "2026-09-14T12:00")}])]
    (is (= 2 (count (:habit-log requests))) "the unused six-year gap is not scanned")))

(deftest supporting-panel-render-test
  (let [cutoff (LocalDate/parse "2026-07-05")
        goal {:xt/id (random-uuid) :goal/label "Best hold" :goal/source :exercise-line
              :goal/measure :duration :goal/aggregation :best :goal/time-zone "UTC"
              :goal/timing :open-ended :goal/starts-on (LocalDate/parse "2026-07-01")
              :goal/target 120}
        m (registry/measurement goal)
        records [{:at (at "2026-07-02T10:00") :duration 80}
                 {:at (at "2026-07-03T10:00") :duration 90}]
        entry {:goal goal :measurement m :now (at "2026-07-05T00:00")
               :progress (calc/numeric-progress goal m records cutoff)
               :history (calc/history goal m records cutoff 84)
               :recent (calc/recent-activity goal m records cutoff 28)}
        html (rum/render-static-markup (goals-page/goal-detail entry cutoff))]
    (is (str/includes? html "Best in the last 28 days"))
    (is (str/includes? html "90 s"))
    (is (not (str/includes? html "170 s")))
    (is (not (str/includes? html "Progress keeps accumulating")))
    (is (not (str/includes? html "Average per elapsed day")))
    (let [dated (assoc-in entry [:goal :goal/timing] :dated)
          dated (assoc-in dated [:goal :goal/ends-on] (LocalDate/parse "2026-07-10"))
          dated (assoc dated :comparison {:status :known :percent 12.5 :amount 80
                                          :window {:start (LocalDate/parse "2025-07-01")}})
          html (rum/render-static-markup (goals-page/goal-detail dated cutoff))]
      (is (str/includes? html "vs 2025"))
      (is (str/includes? html "+12.5%")))))

(deftest chart-clock-markers-test
  (let [goal {:goal/source :habit-log :goal/measure :records :goal/aggregation :total
              :goal/target 7 :goal/timing :dated :goal/time-zone "America/Detroit"
              :goal/starts-on (LocalDate/parse "2026-09-14")
              :goal/ends-on (LocalDate/parse "2026-09-30")}
        m (registry/measurement goal)
        chart (fn [g instant]
                (#'goals-page/numeric-chart
                 {:goal g :measurement m :now instant
                  :progress (calc/numeric-progress g m [] instant)}
                 (calc/local-date instant (calc/zone-of g))))
        markers (fn [cfg] (get-in cfg [:series 0 :markLine :data]))
        late (chart goal (at "2026-09-16T03:25"))]
    (is (= ["2026-09-15T23:25" "2026-09-15"] (mapv :xAxis (markers late))))
    (is (= ["Now" "Projection start"] (mapv #(get-in % [:label :formatter]) (markers late))))
    (is (= (get-in late [:series 0 :data 2 0]) (:xAxis (first (markers late))))
        "Now matches the partial-day endpoint in the goal's zone")
    (is (= ["2026-09-16T00:00" "2026-09-16"]
           (mapv :xAxis (markers (chart goal (at "2026-09-16T04:00"))))))
    (is (= 1 (count (markers (chart (assoc goal :goal/timing :open-ended)
                                    (at "2026-09-16T03:25"))))))
    (is (= ["Now"] (mapv #(get-in % [:label :formatter])
                         (markers (chart (assoc goal :goal/timing :weekly)
                                         (at "2026-09-16T03:25")))))
        "weekly goals have no projection start (roadmap/090)")
    (is (nil? (markers (chart (assoc goal :goal/timing :dated
                                     :goal/ends-on (LocalDate/parse "2026-09-14"))
                              (at "2026-09-16T03:25")))))))

(deftest dashboard-counts-today-test
  (with-open [node (test-xtdb-node [])]
    (let [user (random-uuid)
          book (create! node :book {:user/id user :book/title "Today" :book/total-pages 100})
          base {:user/id user :goal/time-zone "UTC"
                :goal/starts-on (LocalDate/parse "2026-07-01")
                :goal/timing :dated :goal/ends-on (LocalDate/parse "2026-07-10")
                :goal/source :reading-log :goal/book-ids #{book}}
          numeric (create! node :goal (merge base {:goal/label "Reading today"
                                                   :goal/measure :duration
                                                   :goal/aggregation :total :goal/target 36000}))
          completion (create! node :goal (merge base {:goal/label "Finish today"
                                                      :goal/measure :book-completion
                                                      :goal/aggregation :completion}))
          add-log (fn [beginning end fields]
                    (create! node :reading-log
                             (merge {:user/id user :reading-log/book-id book
                                     :reading-log/beginning (at beginning)
                                     :reading-log/time-zone "UTC"}
                                    (when end {:reading-log/end (at end)}) fields)))
          _ (add-log "2026-07-02T09:00" "2026-07-02T10:00" {})
          today (add-log "2026-07-03T11:00" "2026-07-03T12:00"
                         {:reading-log/finished? true :reading-log/end-page 80})
          _ (add-log "2026-07-02T20:00" "2026-07-03T13:00" {:reading-log/end-page 100})
          _ (add-log "2026-07-02T21:00" nil {})
          read-dashboard (fn []
                           (into {} (map (juxt #(get-in % [:goal :xt/id]) identity))
                                 (:active (dashboard/dashboard
                                           (xt/db node) user
                                           {:now (at "2026-07-03T12:00")
                                            :user-settings visible}))))
          entries (read-dashboard)
          p (get-in entries [numeric :progress])]
      (is (= 7200.0 (:logged p)))
      (is (= 3600.0 (:elapsed-logged p)))
      (is (= 3600.0 (:today-logged p)))
      (is (= 7200.0 (second (peek (:series p)))))
      (is (= 1800.0 (:average p)))
      (is (= 4050.0 (:required p)))
      (is (= 2.25 (:ratio p)))
      (is (= -1.0 (:pace-days p)))
      (is (= today (get-in entries [completion :book-progress :completion :log-id])))
      (is (= 80 (get-in entries [completion :book-progress :measures :pages :latest :value])))
      (is (= 3600.0 (:value (peek (get-in entries [numeric :history])))))
      (mutations/soft-delete-entity! (ctx node) {:entity-key :reading-log :entity-id today})
      (let [after (read-dashboard)]
        (is (= 3600.0 (get-in after [numeric :progress :logged])))
        (is (nil? (get-in after [completion :book-progress :completion])))))))

(deftest pinned-goals-test
  (with-open [node (test-xtdb-node [])]
    (let [user    (random-uuid)
          other   (random-uuid)
          base    {:goal/time-zone "UTC" :goal/starts-on (LocalDate/parse "2026-07-01")
                   :goal/timing :open-ended :goal/source :habit-log :goal/measure :records
                   :goal/aggregation :total :goal/target 10}
          goal!   (fn [owner label extra]
                    (create! node :goal (merge base {:user/id owner :goal/label label} extra)))
          beta    (goal! user "beta" {:goal/pinned true})
          alpha   (goal! user "Alpha" {:goal/pinned true})
          _plain  (goal! user "plain" {})
          gone    (goal! user "deleted" {:goal/pinned true})
          _theirs (goal! other "theirs" {:goal/pinned true})
          _       (mutations/soft-delete-entity! (ctx node) {:entity-key :goal :entity-id gone})
          db      (xt/db node)
          pinned  (queries/pinned-goals-for-user db user)]
      (testing "the query returns live pinned goals of this user in label order"
        (is (= [alpha beta] (mapv :xt/id pinned))))
      (testing ":goals limits the dashboard to the given goals"
        (let [data (dashboard/dashboard db user {:now (at "2026-07-03T12:00")
                                                 :user-settings visible
                                                 :goals pinned})]
          (is (= #{alpha beta} (set (map #(get-in % [:goal :xt/id]) (:active data)))))))
      (testing "unpinning dissocs the flag"
        (mutations/update-entity! (ctx node) {:entity-key :goal :entity-id beta
                                              :data {:goal/pinned :db/dissoc}})
        (let [db (xt/db node)]
          (is (= [alpha] (mapv :xt/id (queries/pinned-goals-for-user db user))))
          (is (not (contains? (queries/get-entity-by-id db beta) :goal/pinned)))))
      (testing "no pinned goals renders no home section"
        (is (nil? (goals-page/pinned-goal-cards [])))))))

(deftest visible-goals-test
  (with-open [node (test-xtdb-node [])]
    (let [user   (random-uuid)
          habit  (create! node :habit {:user/id user :habit/label "Private"
                                       :habit/sensitive true})
          base   {:user/id user :goal/time-zone "UTC" :goal/timing :open-ended
                  :goal/starts-on (LocalDate/parse "2026-07-01") :goal/source :habit-log
                  :goal/measure :records :goal/aggregation :total :goal/target 10
                  :goal/pinned true}
          plain  (create! node :goal (assoc base :goal/label "Plain"))
          secret (create! node :goal (assoc base :goal/label "Secret"
                                            :goal/habit-ids #{habit}))
          db     (xt/db node)
          pinned (queries/pinned-goals-for-user db user)
          ids    #(set (map :xt/id %))]
      (is (= #{plain} (ids (dashboard/visible-goals db user pinned visible)))
          "a goal over a sensitive habit stays out of the sidebar")
      (is (= #{plain secret}
             (ids (dashboard/visible-goals db user pinned (assoc visible :show-sensitive true)))))
      (is (empty? (dashboard/visible-goals db user [] visible))))))

(defn- reps-entry
  "A dated rep goal, Sep 16 2026 – Sep 16 2027, with 245 reps over 19 elapsed
   days (the 2026-10-05 dogfood goal), seen at noon on Oct 5."
  [timing today-reps]
  (let [goal (cond-> {:xt/id (random-uuid) :goal/label "Pullup" :goal/source :exercise-line
                      :goal/measure :reps :goal/aggregation :total :goal/time-zone "UTC"
                      :goal/timing timing :goal/target 5000
                      :goal/starts-on (LocalDate/parse "2026-09-16")
                      :goal/ends-on (LocalDate/parse "2027-09-16")}
               (= :weekly timing) (assoc :goal/target 100))
        m (registry/measurement goal)
        now (at "2026-10-05T12:00")
        records (cond-> [{:at (at "2026-09-20T10:00") :reps 245}]
                  (pos? today-reps) (conj {:at (at "2026-10-05T09:00") :reps today-reps}))
        history (calc/history goal m records now 84)]
    {:goal goal :measurement m :now now :cutoff-date (LocalDate/parse "2026-10-05")
     :progress (calc/numeric-progress goal m records now)
     :history history
     :weeks (when (= :weekly timing) (calc/recent-weeks goal history 4))}))

(deftest goals-list-render-test
  (let [html (rum/render-static-markup
              (#'goals-page/goals-list [(reps-entry :dated 0) (reps-entry :weekly 0)
                                        (reps-entry :open-ended 0)]))]
    (testing "one group per family, in order"
      (is (= ["cumulative" "periodic" "other"]
             (map second (re-seq #"data-goal-group=\"(\w+)\"" html)))))
    (testing "cumulative rows show what today needs to hold steady and to reach even pace"
      ;; 245 + 13.7 rounds up to 259; even pace tonight 273.2 rounds up to 274.
      (is (str/includes? html "data-need-keep=\"14\""))
      (is (str/includes? html "data-need-even=\"29\""))
      (is (str/includes? html "347 days left")))
    (testing "a need met today reads as a check"
      (let [html (rum/render-static-markup
                  (#'goals-page/goals-list [(reps-entry :dated 30)]))]
        (is (str/includes? html "data-need-keep=\"0\""))
        (is (str/includes? html "data-need-even=\"0\""))
        (is (str/includes? html "✓"))))
    (testing "rows link to goal pages"
      (is (str/includes? html "href=\"/app/goal/")))))

(deftest cumulative-page-render-test
  (let [html (rum/render-static-markup (#'goals-page/goal-page-body (reps-entry :dated 10)))
        key-value (fn [k] (second (re-find (re-pattern (str "data-key=\"" k "\"[^>]*>([^<]*)<"))
                                           html)))]
    (is (str/includes? html "data-goal-page=\"cumulative\""))
    (is (str/includes? html "data-goal-ruler"))
    (is (= "10" (key-value "today")))
    (is (= "12.9" (key-value "average")))
    (is (= "13.7" (key-value "required")))
    (is (= "−15" (key-value "gap")))
    (is (str/includes? html "/app/exercise/session") "Log opens the workout screen")
    (is (not (str/includes? html "to stay on pace")) "numbers, not sentences")
    (is (not (str/includes? html "<details")) "nothing collapsed"))
  (testing "other kinds keep the detail card"
    (is (str/includes? (rum/render-static-markup
                        (#'goals-page/goal-page-body (reps-entry :weekly 0)))
                       "id=\"goal-detail\""))))
