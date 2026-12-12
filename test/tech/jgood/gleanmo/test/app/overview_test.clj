(ns tech.jgood.gleanmo.test.app.overview-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [tech.jgood.gleanmo.app.overview :as overview]
   [tech.jgood.gleanmo.schema.meta :as sm]
   [tick.core :as t]))

(def ctx {:user/settings {:time-zone "UTC"}})

(deftest timeline-activity-types-test
  (testing "timeline includes reading, exercise, symptoms, and calendar events"
    (is (every? (set overview/recent-activity-types)
                ["reading-log"
                 "calendar-event"
                 "exercise-session"
                 "symptom-episode"
                 "symptom-log"
                 "mood-log"
                 "boulder-session"]))))

(deftest activity-time-test
  (testing "flat beginning/end keys are used for exercise entities"
    (let [start  (t/instant "2026-06-26T12:00:00Z")
          end    (t/instant "2026-06-26T12:45:00Z")
          result (#'overview/activity-time
                  ctx
                  {::sm/type :exercise-session
                   :exercise-session/beginning start
                   :exercise-session/end end})]
      (is (= start (:instant result)))
      (is (= end (:end-instant result)))
      (is (= :beginning (:source result)))))

  (testing "tasks prefer user-facing date anchors over created time"
    (let [due    (t/date "2026-06-27")
          result (#'overview/activity-time
                  ctx
                  {::sm/type :task
                   ::sm/created-at (t/instant "2026-06-01T00:00:00Z")
                   :task/due-on due})]
      (is (= (t/instant "2026-06-27T00:00:00Z") (:instant result)))
      (is (= :task-date (:source result))))))

(deftest timeline-sort-key-test
  (testing "near future appears before farther future"
    (let [now       (t/now)
          near-item {::overview/activity-time
                     {:sort-instant (t/>> now (t/new-duration 1 :hours))}}
          far-item  {::overview/activity-time
                     {:sort-instant (t/>> now (t/new-duration 1 :days))}}]
      (is (neg? (compare (#'overview/timeline-item-sort-key ctx near-item)
                         (#'overview/timeline-item-sort-key ctx far-item)))))))

(deftest edit-form-url-test
  (testing "timeline edit links return to the home page after save"
    (let [entity-id (java.util.UUID/fromString "00000000-0000-0000-0000-000000000001")]
      (is (= (str "/app/crud/form/reading-log/edit/" entity-id
                  "?redirect=%2Fapp")
             (#'overview/edit-form-url "reading-log" entity-id))))))

(deftest render-active-timers-stop-button-test
  (let [timer-id   (java.util.UUID/fromString "00000000-0000-0000-0000-000000000002")
        session-id (java.util.UUID/fromString "00000000-0000-0000-0000-000000000003")
        stop-href  (#'overview/stop-timer-url "project-log" timer-id)
        start      (t/instant "2026-12-08T12:00:00Z")
        rendered   (overview/render-active-timers
                    ctx
                    [{:id         timer-id
                      :href       (#'overview/edit-form-url "project-log" timer-id)
                      :stop-href  stop-href
                      :entity-str "project-log"
                      :label      "Deep work"
                      :start      start}
                     {:id         session-id
                      :href       "/app/exercise/session"
                      :entity-str "exercise-session"
                      :label      "Gym"
                      :start      start}])
        links      (->> (tree-seq coll? seq rendered)
                        (filter #(and (vector? %)
                                      (not (map-entry? %))
                                      (keyword? (first %))
                                      (let [tag (name (first %))]
                                        (or (= tag "a")
                                            (.startsWith tag "a."))))))]
    (testing "stop-timer-url redirects back to home"
      (is (= (str "/app/timer/project-log/" timer-id "/stop?redirect=%2Fapp")
             stop-href)))
    (testing "timer log card includes a one-click icon stop button, session card does not"
      (let [stop-links (filter #(= stop-href (:href (second %))) links)]
        (is (= 1 (count stop-links)))
        (is (= "End session: Deep work" (:aria-label (second (first stop-links)))))
        (is (= 3 (count links)))))))

(deftest entity-status-test
  (let [entity-status #'overview/entity-status
        today         (t/date (t/in (t/now) (t/zone "UTC")))
        past          (t/<< (t/now) (t/new-duration 2 :hours))
        task          (fn [state extra]
                        (merge {::sm/type                :task
                                ::overview/activity-time {:instant past}
                                :task/state              state}
                               extra))]
    (testing "an open task due today or earlier is actionable"
      (is (= :actionable (entity-status ctx (task :later {:task/due-on today}))))
      (is (= :actionable (entity-status ctx (task :now {})))))

    (testing "a done or canceled task is never actionable"
      (is (= :normal (entity-status ctx (task :done {:task/due-on today}))))
      (is (= :normal (entity-status ctx (task :canceled {:task/due-on today}))))
      ;; :now is the strongest actionable signal — a terminal state still wins.
      (is (= :normal (entity-status ctx (task :canceled {:task/state :canceled
                                                         :task/focus-date today})))))

    (testing "a running interval is running, not normal"
      (is (= :running
             (entity-status ctx {::sm/type                :meditation-log
                                 ::overview/activity-time {:instant past}})))
      (doseq [etype [:exercise-session :boulder-session]]
        (is (= :running
               (entity-status ctx {::sm/type                etype
                                   ::overview/activity-time {:instant past}}))
            (str etype " is live while open"))
        (is (= :normal
               (entity-status ctx {::sm/type                etype
                                   ::overview/activity-time {:instant     past
                                                             :end-instant (t/now)}}))
            (str etype " is not live once ended"))))))
