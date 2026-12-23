(ns tech.jgood.gleanmo.test.app.life-calendar-test
  "Render checks for the life-in-weeks page: the birth-date prompt, the grid
   with events, and the write rules on the real create path."
  (:require
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [com.biffweb :refer [test-xtdb-node]]
   [rum.core :as rum]
   [tech.jgood.gleanmo :as main]
   [tech.jgood.gleanmo.app.life-calendar :as life-calendar]
   [tech.jgood.gleanmo.db.mutations :as mutations]
   [tick.core :as t]
   [xtdb.api :as xt])
  (:import
   [java.time LocalDate]
   [java.util UUID]))

(defn- ctx
  [node user-id]
  {:biff.xtdb/node  node
   :biff/db         (xt/db node)
   :biff/malli-opts #'main/malli-opts
   :session         {:uid user-id}
   :params          {}})

(defn- html
  [c]
  (rum/render-static-markup (life-calendar/life-calendar-page c)))

(defn- create-user!
  [node user-id extra]
  (mutations/create-entity! (ctx node user-id)
                            {:entity-key :user
                             :data (merge {:xt/id          user-id
                                           :user/email     (str user-id "@example.com")
                                           :user/joined-at (t/now)
                                           :user/time-zone "UTC"}
                                          extra)}))

(defn- create-event!
  [node user-id data]
  (mutations/create-entity! (ctx node user-id)
                            {:entity-key :life-event
                             :data (merge {:user/id user-id} data)}))

(deftest page-without-birth-date-test
  (with-open [node (test-xtdb-node [])]
    (let [user-id (UUID/randomUUID)]
      (create-user! node user-id {})
      (let [page (html (ctx node user-id))]
        (is (str/includes? page "Set birth date"))
        (is (not (str/includes? page "sd-life-row")))))))

(deftest page-with-events-test
  (with-open [node (test-xtdb-node [])]
    (let [user-id (UUID/randomUUID)]
      ;; Made-up date; no real person's.
      (create-user! node user-id {:user/birth-date (LocalDate/parse "2000-03-10")})
      (testing "no events yet: grid plus an empty state"
        (let [page (html (ctx node user-id))]
          (is (str/includes? page "sd-life-row"))
          (is (str/includes? page "No life events yet"))))
      (create-event! node user-id {:life-event/label     "Example City"
                                   :life-event/category  :place
                                   :life-event/beginning (LocalDate/parse "2010-01-01")})
      (create-event! node user-id {:life-event/label    "Example Milestone"
                                   :life-event/category :relationship
                                   :life-event/day      (LocalDate/parse "2015-06-01")})
      (testing "events color the grid and are listed"
        (let [page (html (ctx node user-id))]
          (is (str/includes? page "k-place"))
          (is (str/includes? page "Example City"))
          (is (str/includes? page "Example Milestone"))
          (is (str/includes? page "Periods"))
          (is (str/includes? page "Milestones"))))
      (testing "the write rules reject an event with both shapes"
        (is (thrown? clojure.lang.ExceptionInfo
                     (create-event! node user-id
                                    {:life-event/label     "Both"
                                     :life-event/category  :other
                                     :life-event/day       (LocalDate/parse "2015-06-01")
                                     :life-event/beginning (LocalDate/parse "2015-06-01")})))))))
