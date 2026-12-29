(ns tech.jgood.gleanmo.test.life-calendar.weeks-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [malli.core :as m]
   [tech.jgood.gleanmo :as main]
   [tech.jgood.gleanmo.life-calendar.weeks :as weeks]
   [tech.jgood.gleanmo.schema.meta :as sm]
   [tech.jgood.gleanmo.schema.rules :as rules])
  (:import
   [java.time LocalDate]
   [java.util UUID]))

(defn- d [s] (LocalDate/parse s))

;; A made-up birth date; no real person's.
(def birth (d "2000-03-10"))

(deftest week-cell-test
  (testing "birth day is the first cell"
    (is (= {:year 0 :week 0} (weeks/week-cell birth birth))))
  (testing "a week later is the second column"
    (is (= {:year 0 :week 1} (weeks/week-cell birth (d "2000-03-17")))))
  (testing "day 6 is still week 0"
    (is (= {:year 0 :week 0} (weeks/week-cell birth (d "2000-03-16")))))
  (testing "each birthday starts a new row"
    (is (= {:year 1 :week 0} (weeks/week-cell birth (d "2001-03-10"))))
    (is (= {:year 26 :week 0} (weeks/week-cell birth (d "2026-03-10")))))
  (testing "the last days of a year of age fold into week 52 (index 51)"
    (is (= {:year 0 :week 51} (weeks/week-cell birth (d "2001-03-09"))))
    (is (= {:year 0 :week 51} (weeks/week-cell birth (d "2001-03-02")))))
  (testing "before birth is nil"
    (is (nil? (weeks/week-cell birth (d "2000-03-09"))))))

(deftest leap-day-birth-test
  (let [leap (d "2004-02-29")]
    (testing "the day before the first non-leap birthday stays in year 0"
      (is (= 0 (:year (weeks/week-cell leap (d "2005-02-28"))))))
    (testing "March 1 of a non-leap year is in the next row"
      (is (= {:year 1 :week 0} (weeks/week-cell leap (d "2005-03-01")))))
    (testing "the next leap day starts year 4"
      (is (= {:year 4 :week 0} (weeks/week-cell leap (d "2008-02-29")))))))

(deftest index-round-trip-test
  (is (= 0 (weeks/cell-index {:year 0 :week 0})))
  (is (= 53 (weeks/cell-index {:year 1 :week 1})))
  (is (= {:year 1 :week 1} (weeks/index->cell 53)))
  (is (= (d "2001-03-17") (weeks/cell-start birth 53))))

(deftest weeks-lived-test
  (is (= 0 (weeks/weeks-lived birth birth)))
  (is (= 0 (weeks/weeks-lived birth (d "1999-01-01"))))
  (is (= 52 (weeks/weeks-lived birth (d "2001-03-10"))))
  (is (= (+ (* 26 52) 41)
         (weeks/weeks-lived birth (d "2026-12-23")))))

(deftest event-span-test
  (let [today (d "2026-12-23")
        now-i (weeks/weeks-lived birth today)]
    (testing "a milestone covers its one week"
      (is (= [52 52] (weeks/event-span birth today {:life-event/day (d "2001-03-12")}))))
    (testing "a milestone before birth is not drawn"
      (is (nil? (weeks/event-span birth today {:life-event/day (d "1999-06-01")}))))
    (testing "a closed period spans beginning to end"
      (is (= [52 104] (weeks/event-span birth today
                                        {:life-event/beginning (d "2001-03-10")
                                         :life-event/end       (d "2002-03-10")}))))
    (testing "an ongoing period runs to today"
      (is (= [52 now-i] (weeks/event-span birth today
                                          {:life-event/beginning (d "2001-03-10")}))))
    (testing "an ongoing period starting in the future covers its first week"
      (let [i (weeks/date->index birth (d "2030-03-10"))]
        (is (= [i i] (weeks/event-span birth today
                                       {:life-event/beginning (d "2030-03-10")})))))
    (testing "a period that began before birth is clipped to birth"
      (is (= [0 52] (weeks/event-span birth today
                                      {:life-event/beginning (d "1995-01-01")
                                       :life-event/end       (d "2001-03-10")}))))
    (testing "a period that ended before birth is not drawn"
      (is (nil? (weeks/event-span birth today
                                  {:life-event/beginning (d "1990-01-01")
                                   :life-event/end       (d "1999-01-01")}))))
    (testing "an event with no dates is not drawn"
      (is (nil? (weeks/event-span birth today {:life-event/label "?"}))))))

(deftest grid-test
  (let [today  (d "2026-12-23")
        city   {:xt/id 1 :life-event/label "City"
                :life-event/beginning (d "2018-01-01")}
        job    {:xt/id 2 :life-event/label "Job"
                :life-event/beginning (d "2020-01-01")
                :life-event/end       (d "2022-01-01")}
        moved  {:xt/id 3 :life-event/label "Moved"
                :life-event/day (d "2018-01-01")}
        g      (weeks/grid birth today [city job moved])
        cells  (:cells g)
        at     (fn [s] (nth cells (weeks/date->index birth (d s))))]
    (testing "default size is 100 rows of 52 weeks"
      (is (= 100 (:rows g)))
      (is (= (* 100 52) (count cells))))
    (testing "statuses split at today's week"
      (is (= :lived (:status (first cells))))
      (is (= :current (:status (nth cells (:lived g)))))
      (is (= :future (:status (nth cells (inc (:lived g))))))
      (is (= (weeks/weeks-lived birth today) (:lived g))))
    (testing "the shorter overlapping period colors the week"
      (is (= "Job" (:life-event/label (:period (at "2021-01-01")))))
      (is (= "City" (:life-event/label (:period (at "2019-01-01")))))
      (is (= "City" (:life-event/label (:period (at "2023-01-01"))))))
    (testing "weeks outside every period have none"
      (is (nil? (:period (at "2010-01-01"))))
      (is (nil? (:period (nth cells (inc (:lived g)))))))
    (testing "milestones land in their week"
      (is (= ["Moved"] (map :life-event/label (:milestones (at "2018-01-01")))))
      (is (= [] (:milestones (at "2018-02-01")))))
    (testing "the grid grows past 100 rows when life does"
      (is (= 106 (:rows (weeks/grid (d "1920-01-01") (d "2025-06-01") [])))))))

(def ^:private base-event
  {:xt/id          (UUID/randomUUID)
   ::sm/type       :life-event
   ::sm/created-at (java.time.Instant/parse "2026-12-23T00:00:00Z")
   :user/id        (UUID/randomUUID)
   :life-event/label    "Example"
   :life-event/category :place})

(deftest life-event-schema-test
  (let [valid? #(m/validate :life-event % main/malli-opts)]
    (is (valid? (assoc base-event :life-event/day (d "2010-06-01"))))
    (is (valid? (assoc base-event
                       :life-event/beginning (d "2010-06-01")
                       :life-event/end (d "2012-06-01"))))
    (is (not (valid? (assoc base-event :life-event/category :hobby))))
    (is (not (valid? (assoc base-event :life-event/day "2010-06-01"))))))

(deftest life-event-rules-test
  (let [errors #(rules/write-errors :life-event % {})]
    (is (rules/needs-check? :life-event {:life-event/label "x"}))
    (is (= {} (errors (assoc base-event :life-event/day (d "2010-06-01")))))
    (is (= {} (errors (assoc base-event :life-event/beginning (d "2010-06-01")))))
    (is (= {} (errors (assoc base-event
                             :life-event/beginning (d "2010-06-01")
                             :life-event/end (d "2010-06-01")))))
    (is (contains? (errors base-event) :life-event/beginning))
    (is (contains? (errors (assoc base-event
                                  :life-event/day (d "2010-06-01")
                                  :life-event/beginning (d "2010-06-01")))
                   :life-event/day))
    (is (contains? (errors (assoc base-event :life-event/end (d "2010-06-01")))
                   :life-event/end))
    (is (contains? (errors (assoc base-event
                                  :life-event/beginning (d "2010-06-01")
                                  :life-event/end (d "2009-06-01")))
                   :life-event/end))))
