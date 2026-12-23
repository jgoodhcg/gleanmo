(ns tech.jgood.gleanmo.schema
  (:require [tick.core :as t]
            [tech.jgood.gleanmo.schema.api-token-schema :as ats]
            [tech.jgood.gleanmo.schema.activity-observation-schema :as aos]
            [tech.jgood.gleanmo.schema.life-event-schema :as les]
            [tech.jgood.gleanmo.schema.location-schema :as ls]
            [tech.jgood.gleanmo.schema.user-schema :as us]
            [tech.jgood.gleanmo.schema.habit-schema :as hs]
            [tech.jgood.gleanmo.schema.ical-url-schema :as is]
            [tech.jgood.gleanmo.schema.meditation-schema :as ms]
            [tech.jgood.gleanmo.schema.exercise-schema :as es]
            [tech.jgood.gleanmo.schema.goal-schema :as gs]
            [tech.jgood.gleanmo.schema.bm-schema :as bs]
            [tech.jgood.gleanmo.schema.medication-schema :as meds]
            [tech.jgood.gleanmo.schema.calendar-event-schema :as ces]
            [tech.jgood.gleanmo.schema.cronometer-schema :as crono]
            [tech.jgood.gleanmo.schema.nutrition-schema :as nutrition]
            [tech.jgood.gleanmo.schema.biometric-schema :as biometric]
            [tech.jgood.gleanmo.schema.project-schema :as ps]
            [tech.jgood.gleanmo.schema.reading-schema :as rs]
            [tech.jgood.gleanmo.schema.cruddy :as cs]
            [tech.jgood.gleanmo.schema.symptom-schema :as ss]
            [tech.jgood.gleanmo.schema.mood-schema :as moods]
            [tech.jgood.gleanmo.schema.bouldering-schema :as bschema]
            [tech.jgood.gleanmo.schema.performance-schema :as perf]
            [tech.jgood.gleanmo.schema.task-schema :as ts]
            [tech.jgood.gleanmo.schema.meta :as sm]))

;; all glenamo/type attributes are the schema key
;;
;; Timer entities: declaring `<entity>/running` beside `<entity>/beginning` and
;; `<entity>/end` is what opts an entity into the write-time running-flag
;; derivation in `db/mutations.clj` — there is no list of timer types in the db
;; or app layer to keep in sync, and this registry is what
;; `schema.utils/running-flag-entities` reads to find them. Omit the attribute
;; on a new timer entity and nothing breaks loudly: its timers keep working,
;; but finding them reverts to scanning the entity's whole history. Five
;; entities carry it today (exercise-session, boulder-session, meditation-log,
;; project-log, reading-log); see :exercise-session/running for the rationale
;; and roadmap/071-timer-running-flag.md for the measurements.
(def ^:private base-schema
  {:instant             [:fn t/instant?]
   :local-date          [:fn t/date?]
   :number              [:fn number?]
   :float               [:fn float?]
   ;; Constrained integer aliases. Fields declare the alias keyword rather
   ;; than an inline `[:int {:min 1}]`, which the CRUD field parser cannot
   ;; dispatch on; see `schema.utils/numeric-aliases`.
   :positive-int        [:int {:min 1}]
   :nonnegative-int     [:int {:min 0}]
   :user/id             :uuid
   :habit/id            :uuid
   :habit-log/id        :uuid
   :exercise/id         :uuid
   :exercise-session/id :uuid
   :exercise-set/id     :uuid
   :exercise-line/id    :uuid
   :location/id         :uuid
   :meditation/id       :uuid
   :meditation-log/id   :uuid
   :bm-log/id           :uuid
   :medication/id       :uuid
   :medication-log/id   :uuid
   :ical-url/id         :uuid
   :calendar-event/id   :uuid
   :life-event/id       :uuid
   :project/id          :uuid
   :project-log/id      :uuid
   :book-source/id      :uuid
   :book/id             :uuid
   :reading-log/id      :uuid
   :symptom-episode/id  :uuid
   :symptom-log/id      :uuid
   :mood-log/id         :uuid
   :boulder-session/id  :uuid
   :boulder-problem/id  :uuid
   :boulder-attempt/id  :uuid
   :task/id             :uuid
   :goal/id             :uuid
   :activity-observation/id :uuid
   :api-token/id        :uuid
   :food/id             :uuid
   :food-log/id         :uuid
   :biometric-log/id    :uuid
   :nutrition-day/id    :uuid
   :cronometer-connection/id :uuid
   :user                us/user
   :habit               hs/habit
   :habit-log           hs/habit-log
   :location            ls/location
   :meditation          ms/meditation
   :meditation-log      ms/meditation-log
   :bm-log              bs/bm-log
   :medication          meds/medication
   :medication-log      meds/medication-log
   :ical-url            is/ical-url
   :calendar-event      ces/calendar-event
   :life-event          les/life-event
   :exercise            es/exercise
   :exercise-session    es/exercise-session
   :exercise-set        es/exercise-set
   :exercise-line       es/exercise-line
   :project             ps/project
   :project-log         ps/project-log
   :book-source         rs/book-source
   :book                rs/book
   :reading-log         rs/reading-log
   :symptom-episode     ss/symptom-episode
   :symptom-log         ss/symptom-log
   :mood-log            moods/mood-log
   :boulder-session     bschema/boulder-session
   :boulder-problem     bschema/boulder-problem
   :boulder-attempt     bschema/boulder-attempt
   :task                ts/task
   :goal                gs/goal
   :cruddy              cs/cruddy
   :performance-report  perf/performance-report
   :activity-observation aos/activity-observation
   :api-token           ats/api-token
   :food                nutrition/food
   :food-log            nutrition/food-log
   :biometric-log       biometric/biometric-log
   :nutrition-day       nutrition/nutrition-day
   :cronometer-connection crono/cronometer-connection})

(def schema
  (update-vals base-schema sm/with-shared-meta))

(def module
  {:schema schema})
