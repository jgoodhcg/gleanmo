(ns tech.jgood.gleanmo.app.life-calendar
  "Memento mori calendar: a whole life as a grid of weeks, overlaid with
   broad life events. Experimental draft — roadmap/113-memento-mori-calendar.md.

   The week math lives in `life-calendar.weeks`; this namespace only reads
   and renders."
  (:require
   [clojure.string :as str]
   [tech.jgood.gleanmo.app.layout :as layout]
   [tech.jgood.gleanmo.app.shared :refer [user-local-date]]
   [tech.jgood.gleanmo.db.queries :as db]
   [tech.jgood.gleanmo.life-calendar.weeks :as weeks]
   [tech.jgood.gleanmo.schema :refer [schema]]
   [tech.jgood.gleanmo.ui :as ui]
   [tech.jgood.gleanmo.ui.icons :as icons])
  (:import
   [java.time.format DateTimeFormatter]))

(def ^:private category-labels
  {:place        "Place"
   :education    "Education"
   :work         "Work"
   :relationship "Relationship"
   :other        "Other"})

(def ^:private date-fmt (DateTimeFormatter/ofPattern "MMM d, yyyy"))

(defn- fmt-date
  [d]
  (when d (.format ^DateTimeFormatter date-fmt d)))

(defn- period-class
  "Color class for a period: its override, or else its category's color."
  [event]
  (str "k-" (name (or (:life-event/color event)
                      (:life-event/category event)
                      :other))))

(defn- milestone-class
  "Color class for a week's milestone dot, or nil for the default ink. When
   several milestones share the week, the first with an override wins."
  [milestones]
  (when-let [color (some :life-event/color milestones)]
    (str "mk-" (name color))))

(defn- event-dates
  "Human date text for a life event: one day, a range, or an open range."
  [event]
  (let [{:life-event/keys [day beginning end]} event]
    (cond
      day       (fmt-date day)
      beginning (str (fmt-date beginning) " – " (or (fmt-date end) "now"))
      :else     "")))

(defn- cell-title
  [birth {:keys [index status period milestones]}]
  (when (or period (seq milestones) (= status :current))
    (let [{:keys [year]} (weeks/index->cell index)]
      (str/join " · "
                (concat [(str "Week of " (fmt-date (weeks/cell-start birth index)))
                         (str "age " year)]
                        (when (= status :current) ["this week"])
                        (when period [(:life-event/label period)])
                        (map :life-event/label milestones))))))

(defn- cell-class
  [{:keys [status period milestones]}]
  (not-empty
   (str/join " "
             (cond-> []
               (= status :lived)   (conj "l")
               (= status :current) (conj "c")
               period              (conj "k" (period-class period))
               (and period (= status :future)) (conj "f")
               (seq milestones)    (conj "m")
               (milestone-class milestones) (conj (milestone-class milestones))))))

(defn- grid-row
  [birth year cells]
  [:div {:key   year
         :class (str "sd-life-row" (when (and (pos? year) (zero? (mod year 10)))
                                     " decade"))}
   [:span.sd-life-age (when (zero? (mod year 5)) year)]
   (for [cell cells]
     [:i (cond-> {:key (:index cell)}
           (cell-class cell)        (assoc :class (cell-class cell))
           (cell-title birth cell)  (assoc :title (cell-title birth cell)))])])

(defn- life-grid
  [birth {:keys [rows lived cells]}]
  [:div.sd-life
   {:role       "img"
    :aria-label (str "Life in weeks: " lived " of " (* rows weeks/weeks-per-row)
                     " weeks lived. Events are listed below.")}
   (for [[year row-cells] (map-indexed vector
                                       (partition weeks/weeks-per-row cells))]
     (grid-row birth year row-cells))])

(defn- kpi
  [icon label value]
  [:div
   [:div.sd-label.inline-flex.items-center.gap-2.text-sd-a3t
    (icon {:class "w-3.5 h-3.5"}) label]
   [:div.sd-big.sd-num value]])

(defn- event-row
  [event]
  [:li.flex.items-center.gap-3.py-2.border-b.border-sd-row
   {:key (:xt/id event)}
   (if (:life-event/beginning event)
     [:span.sd-life-swatch {:class (period-class event) :aria-hidden "true"}]
     [:span.sd-life-swatch.m {:class (milestone-class [event]) :aria-hidden "true"}])
   [:a.min-w-0.flex-1.truncate.text-sd-ink
    {:href (str "/app/crud/form/life-event/edit/" (:xt/id event))}
    (:life-event/label event)]
   [:span.text-sm.text-sd-sub.shrink-0
    (get category-labels (:life-event/category event) "Other")
    " · " (event-dates event)]])

(defn- event-list
  [title events sort-key]
  (when (seq events)
    [:div
     (layout/section-header title (str (count events)))
     [:ul.list-none.p-0.m-0
      (for [e (sort-by sort-key events)]
        (event-row e))]]))

(defn life-calendar-page
  "GET /app/calendar/life — the life-in-weeks grid, or a prompt to set a
   birth date first."
  [{:keys [session biff/db], :as ctx}]
  (let [user-id    (:uid session)
        birth      (:user/birth-date (db/get-entity-by-id db user-id))
        account    (str "/app/users/" user-id "/edit")
        new-event  "/app/crud/form/life-event/new"
        header     (layout/page-header
                    {:title    "Life in Weeks"
                     :subtitle "Each square is one week. Each row is one year of age."
                     :actions  (when birth
                                 [:<>
                                  [:a.sd-btn {:href account} "Birth date"]
                                  [:a.sd-btn.sd-btn-primary {:href new-event}
                                   (icons/plus) "Add life event"]])})]
    (ui/page
     ctx
     (layout/page-shell
      ctx {:width :normal}
      header
      (if-not birth
        (layout/empty-state
         {:message "Set your birth date on your account page to see your life in weeks."
          :action  [:a.sd-btn.sd-btn-primary {:href account} "Set birth date"]})
        (let [today   (user-local-date ctx)
              events  (db/all-for-user-query
                       {:entity-type-str "life-event"
                        :schema          (:life-event schema)}
                       ctx)
              {:keys [rows lived] :as g} (weeks/grid birth today events)
              total   (* rows weeks/weeks-per-row)
              to-go   (max 0 (- (* weeks/default-rows weeks/weeks-per-row) lived))]
          [:div.space-y-6
           [:div.flex.flex-wrap.gap-8
            (kpi icons/calendar-days "Weeks lived" (format "%,d" lived))
            (kpi icons/calendar-days
                 (str "Weeks to " weeks/default-rows)
                 (format "%,d" to-go))
            (kpi icons/calendar-days "Share lived"
                 (format "%.1f%%" (* 100.0 (/ lived total))))]
           (life-grid birth g)
           (if (seq events)
             [:div.space-y-6
              (event-list "Periods" (filter :life-event/beginning events)
                          :life-event/beginning)
              (event-list "Milestones" (filter :life-event/day events)
                          :life-event/day)]
             (layout/empty-state
              {:message "No life events yet. Add places, schools, jobs, and milestones to color the grid."
               :action  [:a.sd-btn {:href new-event} "Add life event"]}))]))))))
