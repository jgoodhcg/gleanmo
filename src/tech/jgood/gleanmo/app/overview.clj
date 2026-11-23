(ns tech.jgood.gleanmo.app.overview
  (:require
   [clojure.string :as str]
   [clojure.tools.logging :as log]
   [com.biffweb :as biff]
   [tech.jgood.gleanmo.app.deferred :as deferred]
   [tech.jgood.gleanmo.app.goals :as goals]
   [tech.jgood.gleanmo.app.layout :as layout]
   [tech.jgood.gleanmo.app.shared :as shared]
   [tech.jgood.gleanmo.app.timers :as timers-app]
   [tech.jgood.gleanmo.crud.views :as crud-views]
   [tech.jgood.gleanmo.crud.views.formatting :as fmt]
   [tech.jgood.gleanmo.db.queries :as db]
   [tech.jgood.gleanmo.db.relation-labels :as rel]
   [tech.jgood.gleanmo.schema :as schema-registry]
   [tech.jgood.gleanmo.schema.meta :as sm]
   [tech.jgood.gleanmo.timer.routes :as timer-routes]
   [tech.jgood.gleanmo.ui :as ui]
   [tech.jgood.gleanmo.ui.icons :as icons]
   [tick.core :as t]))

(def recent-activity-types
  ["task"
   "habit-log"
   "meditation-log"
   "bm-log"
   "medication-log"
   "project-log"
   "reading-log"
   "calendar-event"
   "exercise-session"
   "symptom-episode"
   "symptom-log"
   "mood-log"
   "boulder-session"])

(def recent-activity-order-keys
  {"habit-log"      :habit-log/timestamp,
   "meditation-log" :meditation-log/beginning,
   "bm-log"         :bm-log/timestamp,
   "medication-log" :medication-log/timestamp,
   "project-log"    :project-log/beginning,
   "reading-log"    :reading-log/beginning,
   "calendar-event" :calendar-event/beginning,
   "exercise-session" :exercise-session/beginning,
   "symptom-episode" :symptom-episode/beginning,
   "symptom-log"    :symptom-log/timestamp,
   "mood-log"       :mood-log/timestamp,
   "boulder-session" :boulder-session/beginning})

(defn- overview-activity-types
  [ctx]
  (let [{:keys [show-bm-logs]} (db/resolve-user-settings ctx)]
    (if show-bm-logs
      recent-activity-types
      (vec (remove #{"bm-log"} recent-activity-types)))))

(def event-colors
  {:blue   {:accent "#3b82f6" :muted "rgba(59,130,246,0.18)"}
   :cyan   {:accent "#06b6d4" :muted "rgba(6,182,212,0.18)"}
   :green  {:accent "#22c55e" :muted "rgba(34,197,94,0.18)"}
   :violet {:accent "#8b5cf6" :muted "rgba(139,92,246,0.18)"}
   :red    {:accent "#ef4444" :muted "rgba(239,68,68,0.18)"}
   :orange {:accent "#f97316" :muted "rgba(249,115,22,0.18)"}
   :default {:accent "#8b949e" :muted "rgba(139,148,158,0.18)"}})

(defn event-accent
  [color-key]
  (get event-colors color-key (get event-colors :default)))

(def timeline-type-meta
  {"reading-log"      {:code "READ" :label "reading log" :accent "text-sd-a3t"}
   "meditation-log"   {:code "MED" :label "meditation log" :accent "text-sd-a2t"}
   "project-log"      {:code "PROJ" :label "project log" :accent "text-sd-a4t"}
   "task"             {:code "TASK" :label "task" :accent "text-sd-a3t"}
   "medication-log"   {:code "MEDS" :label "medication log" :accent "text-sd-a4t"}
   "habit-log"        {:code "HABIT" :label "habit log" :accent "text-sd-a3t"}
   "bm-log"           {:code "BM" :label "bm log" :accent "text-sd-a4t"}
   "symptom-log"      {:code "SYMP" :label "symptom log" :accent "text-sd-a2t"}
   "symptom-episode"  {:code "EPISODE" :label "symptom episode" :accent "text-sd-a2t"}
   "mood-log"         {:code "MOOD" :label "mood log" :accent "text-sd-a2t"}
   "boulder-session"  {:code "CLIMB" :label "boulder session" :accent "text-sd-a1t"}
   "calendar-event"   {:code "CAL" :label "calendar event" :accent "text-sd-a3t"}
   "exercise-session" {:code "EX" :label "exercise session" :accent "text-sd-a1t"}
   :default           {:code "ITEM" :label "item" :accent "text-sd-sub"}})

(defn- type-meta
  [etype]
  (get timeline-type-meta etype (get timeline-type-meta :default)))

(defn- url-encode
  [s]
  (java.net.URLEncoder/encode s "UTF-8"))

(defn- edit-form-url
  [etype entity-id]
  (str "/app/crud/form/" etype "/edit/" entity-id
       "?redirect=" (url-encode "/app")))

(defn- user-zone
  [ctx]
  (try
    (java.time.ZoneId/of (shared/get-user-time-zone ctx))
    (catch Exception _
      (java.time.ZoneId/of "UTC"))))

(defn- local-date->instant
  [zone local-date]
  (-> local-date
      (t/at (t/time "00:00"))
      (t/in zone)
      t/instant))

(defn- ->instant
  [ctx v]
  (cond
    (nil? v) nil
    (instance? java.time.Instant v) v
    (instance? java.time.LocalDate v) (local-date->instant (user-zone ctx) v)
    :else (try
            (t/instant v)
            (catch Exception _
              nil))))

(defn- relative-time
  [ctx inst]
  (when inst
    (let [zone     (user-zone ctx)
          now      (t/in (t/now) zone)
          ts       (t/in inst zone)
          in-future (t/> ts now)
          dur      (if in-future
                     (t/between now ts)
                     (t/between ts now))
          secs    (t/seconds dur)
          suffix  (when-not in-future " ago")]
      (cond
        (< secs 60)     (if in-future "in under a minute" "just now")
        (< secs 3600)   (let [m (t/minutes dur)]
                          (str (when in-future "in ")
                               m
                               " min"
                               (when (not= m 1) "s")
                               suffix))
        (< secs 86400)  (let [h (t/hours dur)]
                          (str (when in-future "in ")
                               h
                               " hr"
                               (when (not= h 1) "s")
                               suffix))
        (< secs 604800) (let [d (t/days dur)]
                          (str (when in-future "in ")
                               d
                               " day"
                               (when (not= d 1) "s")
                               suffix))
        :else           (let [w (int (/ (t/days dur) 7))]
                          (str (when in-future "in ")
                               w
                               " week"
                               (when (not= w 1) "s")
                               suffix))))))

(defn- find-time-field
  [entity etype pattern]
  (->> entity
       (filter (fn [[k v]]
                 (let [k-ns (namespace k)]
                   (and v
                        (keyword? k)
                        (or (= k-ns etype)
                            (str/starts-with? k-ns (str etype ".")))
                        (str/includes? (name k) pattern)))))
       first))

(defn- task-anchor
  [entity]
  (or (:task/done-at entity)
      (:task/due-on entity)
      (:task/focus-date entity)))

(defn- activity-time
  "Pick the most meaningful timeline bounds for an entity."
  [ctx entity]
  (let [etype            (some-> entity
                                 ::sm/type
                                 name)
        [timestamp-key timestamp] (when etype
                                    (find-time-field entity etype "timestamp"))
        [beginning-key beginning] (when etype
                                    (find-time-field entity etype "beginning"))
        [end-key end]             (when etype
                                    (find-time-field entity etype "end"))
        task-time        (when (= etype "task")
                           (task-anchor entity))
        created-at       (::sm/created-at entity)
        start-instant    (or (->instant ctx timestamp)
                             (->instant ctx beginning)
                             (->instant ctx task-time)
                             (->instant ctx created-at))
        end-instant      (->instant ctx end)
        source           (cond
                           timestamp  :timestamp
                           beginning  :beginning
                           task-time  :task-date
                           created-at :created-at
                           :else      :unknown)]
    {:instant       start-instant,
     :end-instant   end-instant,
     :sort-instant  (or start-instant created-at (t/epoch)),
     :source        source,
     :timestamp-key timestamp-key,
     :beginning-key beginning-key,
     :end-key       end-key}))

(defn- entity-title
  [entity]
  (let [etype (name (::sm/type entity))]
    (or (not-empty (get entity (keyword etype "label")))
        (case etype
          "exercise-session" "Workout"
          "boulder-session" "Bouldering"
          (str/capitalize (:label (type-meta etype)))))))

(defn- present-value?
  [v]
  (cond
    (nil? v)    false
    (string? v) (not (str/blank? v))
    (coll? v)   (boolean (seq v))
    :else       true))

(defn- activity-duration
  [ctx entity etype]
  (when-let [entity-schema (get schema-registry/schema (keyword etype))]
    (:duration (crud-views/build-time-display
                entity etype (crud-views/get-display-fields entity-schema) ctx))))

(declare timeline-time)

(def ^:private session-entities
  "Session types with their own live screen instead of a Timers page section.
   They show on the Running now strip and link to that screen; they are not
   in `timers-app/timer-entities`, so the Timers page stays unchanged."
  [{:entity-key    :exercise-session
    :entity-str    "exercise-session"
    :href          "/app/exercise/session"
    :label-keys    [:exercise-session/label :exercise-session/location]
    :default-label "Workout"}
   {:entity-key    :boulder-session
    :entity-str    "boulder-session"
    :href          "/app/boulder/session"
    :label-keys    [:boulder-session/label :boulder-session/gym]
    :default-label "Bouldering"}])

(defn- running-session-summaries
  [ctx]
  (let [user-id       (-> ctx :session :uid)
        user-settings (db/resolve-user-settings ctx)]
    (doall
     (for [{:keys [entity-key entity-str href label-keys default-label]}
           session-entities
           :let [beginning-key (keyword entity-str "beginning")]
           session (db/active-timers-for-user
                    (:biff/db ctx) user-id entity-key
                    beginning-key (keyword entity-str "end")
                    :user-settings user-settings)]
       {:id         (:xt/id session)
        :href       href
        :entity-str entity-str
        :label      (or (some #(not-empty (get session %)) label-keys)
                        default-label)
        :start      (get session beginning-key)}))))

(defn- active-timer-summaries
  [ctx]
  ;; Sequential on purpose: these overlap the dashboard cascade via a future,
  ;; and total in-flight queries are kept low to avoid thrashing the small
  ;; prod box (see roadmap/013-dashboard-performance.md).
  (concat
   (->> @timers-app/timer-entity-configs
        (map
         (fn [{:keys [entity-str display-name config]}]
           (let [{:keys [relationship-key beginning-key]} config]
             (doall
              (for [timer (timer-routes/fetch-active-timers ctx config)
                    :let [start     (get timer beginning-key)
                          parent-id (get timer relationship-key)]]
                {:id        (:xt/id timer)
                 :href      (edit-form-url entity-str (:xt/id timer))
                 :entity-str entity-str
                 :type      display-name
                 :label     (or (rel/relationship-label ctx parent-id)
                                "Active timer")
                 :start     start})))))
        (apply concat))
   (running-session-summaries ctx)))

(defn- render-active-timers
  [ctx timers]
  (when (seq timers)
    [:section.space-y-3
     [:div.sd-section
      [:h2 [:span.sd-run-dot] "Running now"]
      [:div.sd-section-meta (str (count timers) " active")]]
     [:div.grid.grid-cols-1.md:grid-cols-3.gap-3
      (for [{:keys [id href entity-str label start]} timers
            :let [meta (type-meta entity-str)
                  {:keys [code]} meta
                  type-label (:label meta)]]
        [:a.flex.items-stretch.gap-3.rounded-xl.border-2.border-sd-row.py-3.pl-3.pr-4.no-underline.transition-colors.hover:border-sd-a3
         {:key (str id)
          :href href}
         [:span.sd-run-bar {:aria-hidden "true"}]
         [:div.flex.flex-1.min-w-0.items-center.justify-between.gap-3
          [:div.flex.items-center.gap-3.min-w-0
           [:div.flex.h-8.w-8.shrink-0.items-center.justify-center.text-sd-warnt
            (icons/entity-icon entity-str {:class "w-5 h-5"})]
           [:div.min-w-0
            [:div.text-sm.font-semibold.text-white.truncate label]
            [:div.text-xs.text-gray-500.uppercase.tracking-wide
             (or type-label code)]]]
          [:div.text-right.shrink-0
           ;; Elapsed ticks client-side off data-epoch-ms rather than freezing
           ;; at whatever it was when the fragment rendered.
           [:div.text-sm.font-semibold.text-sd-warnt.tabular-nums
            {:data-epoch-ms (shared/epoch-ms start)
             :data-fmt      "session"}
            "…"]
           [:div.text-xs.text-gray-500 (str "started " (or (timeline-time ctx start) ""))]]]])]
     [:script (biff/unsafe shared/tick-script)]]))

(defn- timeline-date
  [ctx instant]
  (some-> instant
          (t/in (user-zone ctx))
          t/date))

(defn- timeline-time
  [ctx instant]
  (when instant
    (->> (t/in instant (user-zone ctx))
         (t/format (t/formatter "h:mm a")))))

(defn- timeline-item-sort-key
  [_ctx entity]
  (let [now     (t/now)
        instant (get-in entity [::activity-time :sort-instant])
        future? (and instant (t/> instant now))
        millis  (some-> instant t/long)]
    (if future?
      [0 millis]
      [1 (- (or millis 0))])))

(defn- dedupe-entities
  [entities]
  (vals
   (reduce (fn [acc entity]
             (assoc acc (:xt/id entity) entity))
           {}
           entities)))

(def ^:private overview-per-type-limit
  "Per-type fetch bound for the unbounded fallback read."
  100)

(def ^:private overview-window-days
  "How far back the merged activity scan reaches. Long enough that the
   timeline and the week counts are always answered from inside it, short
   enough that each type's scan seeks into its index instead of walking the
   type's whole history."
  90)

(def ^:private overview-stats-window-days
  "Everything at or after this is materialized, because the stats strip counts
   entries today and over the last seven days and has to count them exactly.
   Eight rather than seven so a timezone offset can never clip the oldest day."
  8)

(def ^:private overview-timeline-sample
  "How many of the newest entries to materialize for the timeline. The rendered
   list is 18; the slack absorbs dedupe and the future-item filter."
  60)

(def ^:private overview-fallback-threshold
  "Below this many items the windowed read is treated as having come back
   empty-handed and the unbounded per-type read runs instead — see
   `fetch-overview-items`."
  18)

(defn- fetch-overview-items
  "Single bounded fetch of recent entities shared by the timeline and stats.

   The windowed merged read is the fast path. It can only come back short when
   the user has logged almost nothing in the last `overview-window-days`, and
   for that case a blank home page is a worse answer than a slow one — so it
   falls back to the per-type read over all history."
  [ctx]
  (let [user-id  (-> ctx :session :uid)
        db*      (:biff/db ctx)
        types    (overview-activity-types ctx)
        settings (db/resolve-user-settings ctx)
        now      (t/now)
        windowed (db/recent-activity-across-types
                  db*
                  user-id
                  {:entity-types  types
                   :order-keys    recent-activity-order-keys
                   :since         (t/<< now (t/new-duration overview-window-days :days))
                   :full-since    (t/<< now (t/new-duration overview-stats-window-days :days))
                   :limit         overview-timeline-sample
                   :user-settings settings})
        items    (if (< (count windowed) overview-fallback-threshold)
                   (db/dashboard-recent-entities
                    db*
                    user-id
                    {:entity-types   types
                     :per-type-limit overview-per-type-limit
                     :order-keys     recent-activity-order-keys
                     :user-settings  settings})
                   windowed)]
    (map #(assoc % ::activity-time (activity-time ctx %)) items)))

(defn dashboard-stats
  "Compute lightweight dashboard stats from an already-fetched bounded set of
   entities and active-timer summaries. The single-arg arity fetches its own
   data for standalone use (e.g. the /app/overview/stats fragment)."
  ([ctx]
   (dashboard-stats ctx (fetch-overview-items ctx) (active-timer-summaries ctx)))
  ([ctx items timers]
   (let [user-id       (-> ctx :session :uid)
         user-settings (db/resolve-user-settings ctx)
         zone          (user-zone ctx)
         now-zoned     (t/in (t/now) zone)
         today         (t/date now-zoned)
         week-start    (t/<< today (t/new-period 6 :days))
         activity-date (fn [entity]
                         (some-> entity ::activity-time :instant (t/in zone) t/date))
         count-since   (fn [start-date]
                         (count (filter (fn [e]
                                          (when-let [d (activity-date e)]
                                            (and (t/>= d start-date)
                                                 (t/<= d today))))
                                        items)))
         entries-today (count-since today)
         entries-week  (count-since week-start)
         active-timers (count timers)
         distinct-types (count (distinct (map ::sm/type items)))
         now-tasks (db/count-tasks-by-state (:biff/db ctx) user-id :now
                                            :user-settings user-settings)]
     (log/info "Dashboard stats"
               {:entries-today entries-today
                :entries-week  entries-week
                :active-timers active-timers
                :distinct-types distinct-types
                :now-tasks now-tasks
                :sample-count (count items)
                :week-start week-start})
     {"Now tasks"        now-tasks
      "Entries today"    entries-today
      "This week"        entries-week
      "Active timers"    active-timers})))

(defn upcoming-events
  "Fetch near-future calendar events."
  [ctx {:keys [limit], :or {limit 5}}]
  (let [user-id (-> ctx :session :uid)]
    (db/dashboard-upcoming-events
     (:biff/db ctx)
     user-id
     {:limit         limit
      :user-settings (db/resolve-user-settings ctx)})))

(defn recent-activity
  "Select recent (non-future) entries from already-fetched overview items."
  [_ctx items {:keys [limit], :or {limit 10}}]
  (let [now (t/now)]
    (->> items
         (remove #(t/> (get-in % [::activity-time :sort-instant]) now))
         (sort-by (comp :sort-instant ::activity-time) #(compare %2 %1))
         (take limit))))

(defn timeline-activity
  "Build past and near-future timeline entries from already-fetched items."
  [ctx items {:keys [limit upcoming-limit], :or {limit 18 upcoming-limit 6}}]
  (let [recent   (recent-activity ctx items {:limit (* 2 limit)})
        upcoming (upcoming-events ctx {:limit upcoming-limit})]
    (->> (concat recent upcoming)
         dedupe-entities
         (map #(assoc % ::activity-time (activity-time ctx %)))
         (sort-by #(timeline-item-sort-key ctx %))
         (take limit))))

(defn render-upcoming-events
  "Render near-future calendar events."
  [ctx]
  (let [events (upcoming-events ctx {:limit 5})]
    [:div.border.border-dark.bg-dark-surface.rounded-lg.p-4.space-y-3
     [:div.space-y-1
      [:p.text-xs.text-gray-400.uppercase.tracking-wide "Upcoming events"]]
     (if (seq events)
       [:div.grid.grid-cols-1.md:grid-cols-2.gap-2
        (for [e events
              :let [label   (or (:calendar-event/label e) "Untitled event")
                    start   (or (:calendar-event/beginning e) (::sm/created-at e))
                    rel     (relative-time ctx start)
                    {:keys [accent]} (event-accent (:calendar-event/color-neon e))
                    href    (str "/app/crud/form/calendar-event/edit/" (:xt/id e))]]
          [:a {:class "group relative overflow-hidden rounded-lg border border-dark bg-dark/80 hover:bg-dark transition-colors"
               :key (str (:xt/id e))
               :href href
               :style {:box-shadow "0 6px 18px rgba(0,0,0,0.22)"}}
           [:div.absolute.left-0.top-0.bottom-0.w-1 {:style {:background accent}}]
           [:div.flex.items-start.gap-3.px-4.py-3
            [:div.flex-1.min-w-0.space-y-1
             [:div.flex.items-center.gap-2
              [:div.font-semibold.text-white.truncate label]
              (when rel
                [:span.text-xs.uppercase.tracking-wide.text-gray-500.ml-auto rel])]
             (when-let [desc (:calendar-event/summary e)]
               [:div.text-sm.text-gray-400.truncate desc])]]])]
       [:p.text-sm.text-gray-400 "No upcoming events found."])]))

(defn stats-strip
  "Simple stat strip for the dashboard. Accepts a map of stat label->value."
  [stats]
  [:div.border.border-dark.bg-dark-surface.rounded-lg.p-4.text-sm
   [:div.grid.grid-cols-2.md:grid-cols-4.gap-4
    (for [[label value] stats]
      [:div.flex.flex-col.gap-1 {:key label}
       [:span.text-gray-400.uppercase.tracking-wide.text-xs label]
       [:span.text-white.font-semibold (or value "—")]])]])

(defn- formatted-field-value
  [entity {:keys [field-key input-type]} ctx]
  (let [value (get entity field-key)]
    (case input-type
      :single-relationship
      (or (rel/relationship-label ctx value) "")

      :many-relationship
      (str/join ", " (keep #(rel/relationship-label ctx %) value))

      :enum
      (some-> value name)

      :set-enum
      (str/join ", " (map name (sort-by name value)))

      :boolean
      (if value "Yes" "No")

      (:string :number :float :int :local-date)
      (str value)

      (fmt/format-cell-value input-type value ctx))))

(defn- priority-field-values
  [entity ctx]
  (when-let [etype (some-> entity ::sm/type name)]
    (when-let [entity-schema (get schema-registry/schema (keyword etype))]
      (let [display-fields (crud-views/get-display-fields entity-schema)]
        (->> display-fields
             (filter crud-views/prioritized-field?)
             (sort-by crud-views/get-field-priority)
             (keep (fn [{:keys [field-key input-label], :as field}]
                     (let [value (get entity field-key)]
                       (when (present-value? value)
                         {:field-key field-key
                          :label     input-label
                          :node      (formatted-field-value entity field ctx)})))))))))

(def ^:private terminal-task-states
  "Task states past which nothing is left to do."
  #{:done :canceled})

(defn- entity-status
  [ctx entity]
  (let [etype   (some-> entity ::sm/type name)
        start   (get-in entity [::activity-time :instant])
        end     (get-in entity [::activity-time :end-instant])
        future? (and start (t/> start (t/now)))
        today   (t/date (t/in (t/now) (user-zone ctx)))]
    (cond
      (and start
           (nil? end)
           (#{"project-log" "reading-log" "meditation-log"
              "exercise-session" "boulder-session"} etype))
      :running

      future? :scheduled

      (and (= etype "task")
           ;; A done or canceled task is never actionable, whatever its due
           ;; or focus date says.
           (not (terminal-task-states (:task/state entity)))
           (or (= :now (:task/state entity))
               (some->> (:task/due-on entity) (t/>= today))
               (some->> (:task/focus-date entity) (t/>= today))))
      :actionable

      :else :normal)))

(defn- group-label
  [ctx date]
  (let [zone      (user-zone ctx)
        today     (t/date (t/in (t/now) zone))
        yesterday (t/<< today (t/new-period 1 :days))
        tomorrow  (t/>> today (t/new-period 1 :days))]
    (cond
      (t/> date tomorrow) "Upcoming"
      (= date today) "Today"
      (= date tomorrow) "Tomorrow"
      (= date yesterday) "Yesterday"
      :else (t/format (t/formatter "EEEE") date))))

(defn- group-date
  [date]
  (t/format (t/formatter "MMM d") date))

(defn- timeline-groups
  "Group timeline items: all future items collapse into one leading
   'Upcoming' group; past/today items group per day as before."
  [ctx items]
  (let [today     (t/date (t/in (t/now) (user-zone ctx)))
        item-date (fn [entity]
                    (timeline-date ctx (get-in entity [::activity-time :instant])))
        future?   (fn [entity]
                    (some-> (item-date entity) (t/> today)))
        upcoming  (filter future? items)
        day-groups (->> items
                        (remove future?)
                        (reduce
                         (fn [groups entity]
                           (let [date (item-date entity)]
                             (if (= date (:date (peek groups)))
                               (conj (pop groups)
                                     (update (peek groups) :items conj entity))
                               (conj groups {:date date :items [entity]}))))
                         []))]
    (cond->> (seq day-groups)
      (seq upcoming) (cons {:upcoming? true :items (vec upcoming)}))))

(defn- render-group-header
  [ctx {:keys [date items upcoming?]}]
  (let [date-text (if upcoming?
                    (let [dates (sort (keep #(timeline-date ctx (get-in % [::activity-time :instant]))
                                            items))
                          from  (first dates)
                          to    (last dates)]
                      (when from
                        (if (= from to)
                          (group-date from)
                          (str (group-date from) " – " (group-date to)))))
                    (group-date date))]
    [:h3.flex.items-baseline.gap-2.px-1.text-sd-sub
     [:span.sd-tag (if upcoming? "Upcoming" (group-label ctx date))]
     (when date-text
       [:span.text-xs.text-sd-a3t date-text])]))

(defn- render-timeline-row
  [ctx entity show-date?]
  (let [etype (name (::sm/type entity))
        {:keys [label accent]} (type-meta etype)
        [title-field & detail-fields] (priority-field-values entity ctx)
        title (if (present-value? (:node title-field)) (:node title-field) (entity-title entity))
        start (get-in entity [::activity-time :instant])
        status (entity-status ctx entity)
        duration (activity-duration ctx entity etype)]
    [:a.sd-timeline-row.no-underline.hover:bg-sd-row.focus-visible:outline.focus-visible:outline-2.focus-visible:outline-sd-a1
     {:href (edit-form-url etype (:xt/id entity))
      :data-etype etype}
     [:time.block.text-xs.leading-4.tabular-nums.text-sd-a3t {:datetime (str start)}
      (timeline-time ctx start)
      (when show-date?
        [:span.block (some-> (timeline-date ctx start) group-date)])]
     (icons/entity-icon etype {:class accent})
     [:div.min-w-0
      [:div.truncate.text-sm.font-semibold.leading-5.text-sd-ink
       {:title (when (string? title) title)} title]
      [:div.truncate.text-xs.leading-4.text-sd-sub
       (str/capitalize label)
       (for [{:keys [field-key label node]} detail-fields]
         [:span {:key (str field-key)} " · " label " " node])]]
     [:span.text-right.text-xs.leading-4.tabular-nums.text-sd-sub
      (case status
        :running [:span.inline-flex.items-center.gap-1.text-sd-warnt [:span.sd-run-dot] "Live"]
        :actionable [:span.text-sd-warnt "Due today"]
        :scheduled [:span.text-sd-a2t "Scheduled"]
        nil)
      (when duration [:span.block.whitespace-nowrap duration])]]))

(defn render-activity-feed
  "Render the Home timeline in chronological groups across entity types."
  [ctx items]
  [:section.space-y-4
   (layout/section-header "Activity timeline")
   (if (seq items)
     [:div.space-y-5
      (for [{:keys [date items upcoming?] :as group} (timeline-groups ctx items)]
        [:section.space-y-1 {:key (if upcoming? "upcoming" (str date))}
         (render-group-header ctx group)
         [:div
          (for [entity items]
            (render-timeline-row ctx entity upcoming?))]])]
     [:p.text-sm.text-sd-sub "No recent activity."])])

(defn stats-section
  [ctx]
  [:div#overview-stats
   (stats-strip (dashboard-stats ctx))])

(defn upcoming-events-section
  [ctx]
  [:div#overview-events
   (render-upcoming-events ctx)])

(defn- recent-activity-section
  "Fetch overview data once and render timers and the timeline from it.
   `goals-region` sits between the timers and the timeline."
  [{:keys [params] :as ctx} goals-region]
  (let [limit (try
                (some-> (:limit params) Integer/parseInt)
                (catch Exception _ nil))
        ctx    (assoc ctx ::rel/rel-cache (atom {}))
        ;; Items and timers are independent reads — overlap them.
        items-future (future (doall (fetch-overview-items ctx)))
        timers (active-timer-summaries ctx)
        items  @items-future
        timeline-items (timeline-activity ctx items {:limit (or limit 18)})]
    (rel/prewarm-relation-cache! ctx timeline-items)
    [:div#overview-recent
     [:div.space-y-5
      (render-active-timers ctx timers)
      goals-region
      (render-activity-feed ctx timeline-items)]]))

(def ^:private skeleton-type-cycle
  ["reading-log" "habit-log" "medication-log"
   "exercise-session" "meditation-log" "calendar-event"])

(defn- timeline-skeleton
  "Static placeholder shaped like the timeline."
  []
  [:div
   (layout/section-header "Activity timeline" "Loading…")
   [:div.h-3.w-20.rounded.bg-sd-row.my-2 {:aria-hidden "true"}]
   (for [etype skeleton-type-cycle]
     [:div.sd-timeline-row {:key etype :aria-hidden "true"}
      [:div.h-3.w-10.rounded.bg-sd-row]
      (icons/entity-icon etype {:class "w-4 h-4 text-sd-sub"})
      [:div.space-y-2
       [:div.h-3.rounded.bg-sd-row {:class "w-1/2"}]
       [:div.h-3.rounded.bg-sd-row {:class "w-1/3"}]]])])

(defn- pinned-goals-region
  "Pinned goal cards when this render computes the goals tier, their
   label-only skeleton otherwise."
  [ctx]
  (if (deferred/wants? ctx :goals)
    [:div {:id "home-pinned-goals"}
     (goals/pinned-goal-cards (goals/pinned-goal-entries ctx))]
    [:div (deferred/skeleton-attrs "home-pinned-goals")
     (goals/pinned-goals-skeleton ctx)]))

(defn- recent-skeleton
  []
  [:div (deferred/skeleton-attrs "overview-recent")
   (timeline-skeleton)])

(defn overview-shell
  "Home before its data: the timeline skeleton and two loaders. The timeline
   tier (timers, timeline, stats) fills first; pinned goals follow it rather
   than run beside it, so goal computation never overlaps the timeline's
   queries (roadmap/091-pinned-goals.md, roadmap/098-perceived-performance.md)."
  [ctx]
  [:div.flex.flex-col.space-y-5
   ;; Visually hidden: home leads with Running Now and the timeline, and a
   ;; visible title would spend vertical space on the most-used page to say
   ;; nothing. Screen readers and the page-heading invariant still need one.
   [:h1.sr-only "Home"]
   (recent-skeleton)
   (deferred/loader ctx {:tier :timeline :region-ids ["overview-recent"]})
   (deferred/loader ctx {:tier :goals :after :timeline
                         :region-ids ["home-pinned-goals"]})])

(defn overview-full
  "Home with every region computed, or only the tier a loader asked for."
  [ctx]
  [:div.flex.flex-col.space-y-5
   [:h1.sr-only "Home"]
   (if (deferred/wants? ctx :timeline)
     (recent-activity-section ctx (pinned-goals-region ctx))
     [:<> (recent-skeleton) (pinned-goals-region ctx)])])

(defn stats-fragment
  [ctx]
  {:status  200
   :headers {"content-type" "text/html"}
   :body    (ui/fragment ctx (stats-section ctx))})

(defn upcoming-events-fragment
  [ctx]
  {:status  200
   :headers {"content-type" "text/html"}
   :body    (ui/fragment ctx (upcoming-events-section ctx))})
