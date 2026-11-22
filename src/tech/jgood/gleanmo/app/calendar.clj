(ns tech.jgood.gleanmo.app.calendar
  (:require
   [clojure.string :as str]
   [clojure.tools.logging :as log]
   [com.biffweb :as biff]
   [potpuri.core :as pot]
   [tech.jgood.gleanmo.app.layout :as layout]
   [tech.jgood.gleanmo.app.shared :refer [get-user-time-zone str->instant!]]
   [tech.jgood.gleanmo.db.mutations :as mutations]
   [tech.jgood.gleanmo.db.queries :as db]
   [tech.jgood.gleanmo.ui :as ui]
   [tech.jgood.gleanmo.ui.icons :as icons]
   [tick.core :as t]))

(defn- event-accent
  [color]
  (case color
    :cyan   "border-sd-a1t"
    :green  "border-sd-a3t"
    :violet "border-sd-a2t"
    :red    "border-sd-warnt"
    :orange "border-sd-a4t"
    "border-sd-ink"))

(defn calendar-day-cell
  "Renders a single day cell for the calendar grid."
  [year month day month-name days-in-month next-month-days
   events-by-date]
  (let [current-date        (t/date (str year
                                         "-" (format "%02d" month)
                                         "-" (format "%02d" day)))
        today               (t/today)
        day-of-week         (t/int (t/day-of-week current-date))
        is-today            (= current-date today)
        is-weekend          (or (= day-of-week 6) (= day-of-week 7)) ; Saturday
                                                                     ; = 6,
                                                                     ; Sunday =
                                                                     ; 7
        is-past             (t/< current-date today)
        is-last-day         (= day days-in-month)
        is-last-month       (= month 12)
        needs-bottom-border (or is-last-month (> day next-month-days))
        date-str            (str year
                                 "-" (format "%02d" month)
                                 "-" (format "%02d" day))
        border-classes      (str (if is-today "border-2 border-neon-gold" "border-t border-l border-dark")
                                 (when (and is-last-day (not is-today)) " border-r")
                                 (when (and needs-bottom-border (not is-today)) " border-b"))
        ;; Background: weekends get subtle surface; weekdays transparent
        bg-class            (cond
                              is-weekend "bg-dark-surface"
                              :else      "")
        text-classes        (if is-past "text-sd-sub" "text-sd-ink")
        ;; Get events for this day
        day-events          (get events-by-date date-str [])
        date-label          (str month-name " " day ", " year)]
    [:div.day-cell.relative.text-xs
     {:key (str month "-" day)
      :class (str border-classes " " bg-class " " text-classes)
      :style {:width "calc(100% / 31)" :aspect-ratio "3/4"}}
     [:button.absolute.inset-0.w-full.cursor-pointer.text-left.hover:outline.hover:outline-2.hover:outline-sd-a1.focus-visible:outline.focus-visible:outline-2.focus-visible:outline-sd-a1
      {:type "button"
       :title date-label
       :aria-label (str "Add event on " date-label)
       :hx-get (str "/app/calendar/event-form?date=" date-str)
       :hx-target "#bc-modal"
       :hx-swap "innerHTML"}
      [:span.absolute.top-1.left-1 day]]

     (when (seq day-events)
       [:div.pointer-events-none.absolute.top-5.left-0.right-0.bottom-0
        {:class "space-y-0.5"}
        (for [event (take 3 day-events)]
          [:a.pointer-events-auto.block.truncate.border-l-2.bg-sd-bg.text-sd-ink.no-underline.hover:underline.focus-visible:outline.focus-visible:outline-sd-a1
           {:key (:xt/id event)
            :class (str "px-0.5 " (event-accent (:calendar-event/color-neon event)))
            :title (:calendar-event/label event)
            :href (str "/app/crud/form/calendar-event/edit/" (:xt/id event))}
           (:calendar-event/label event)])])]))

(defn htmx-modal-container
  "Renders the HTMX modal container for the calendar."
  []
  [:div#bc-modal.fixed.inset-0.z-50.flex.items-center.justify-center.bg-black.bg-opacity-50.hidden
   {:hx-on
    "htmx:afterSwap: (this.innerHTML.trim()===''? this.classList.add('hidden') : this.classList.remove('hidden'))"}])

(defn calendar-month-row
  [{:keys [year
           month
           events-by-date]}]
  (let [first-day       (t/date
                         (str year "-" (format "%02d" month) "-01"))
        month-name      (t/format (t/formatter "MMM") first-day)
        last-day        (t/last-day-of-month first-day)
        days-in-month   (t/day-of-month last-day)
        days            (range 1 (inc days-in-month))
        ;; Calculate next month's days to determine which cells
        ;; need bottom borders
        next-month-days (if (< month 12)
                          (let [next-first-day (t/date (str year
                                                            "-"
                                                            (format
                                                             "%02d"
                                                             (inc
                                                              month))
                                                            "-01"))
                                next-last-day  (t/last-day-of-month
                                                next-first-day)]
                            (t/day-of-month next-last-day))
                          0)] ; December has no next month
    [:div.month-row.flex.items-center.w-full {:key month}
     [:div.month-label.w-8.px-1.mx-0.flex-shrink-0.text-primary.font-medium.text-sm.text-right.uppercase
      {:title month-name}
      month-name]
     [:div.days-container.flex.flex-1.min-w-0.border.border-transparent.hover:border-gray-600.rounded-md.transition-colors
      (for [day days]
        (calendar-day-cell year
                           month
                           day
                           month-name
                           days-in-month
                           next-month-days
                           events-by-date))]]))

(defn year-calendar
  [{:keys [session biff/db params], :as ctx}]
  (let [;; Determine which year to display: prefer query param with sane bounds
        current-year   (t/int (t/year (t/today)))
        year-param     (:year params)
        parsed-year    (when (some? year-param)
                         (try
                           (Integer/parseInt (str year-param))
                           (catch Exception _ nil)))
        year           (cond
                         (and parsed-year (<= 1900 parsed-year 2100)) parsed-year
                         :else                                          current-year)
        months         (range 1 13)
        ;; Query events for the user and current year
        user-id        (:uid session)
        user-tz        (get-user-time-zone ctx)
        events         (when user-id
                         (db/get-events-for-user-year db user-id year user-tz))

        ;; Group events by date string (YYYY-MM-DD)
        events-by-date (group-by (fn [event]
                                   (let [dt   (:calendar-event/beginning event)
                                         zone (java.time.ZoneId/of (or user-tz
                                                                       "UTC"))]
                                     (when dt
                                       (-> dt
                                           (t/in zone)
                                           (t/date)
                                           str))))
                                 events)]

    (ui/page
     ctx
     (layout/page-shell
      ctx {:width :full}
      [:div.md:hidden
       (layout/card
        (layout/page-header {:title "Desktop View Required"})
        [:p.mt-4.text-sd-sub
         "The year-at-a-glance calendar is designed for desktop viewing to show all 12 months and events clearly."]
        [:p.text-sm.text-sd-sub
         "Please use a larger screen (tablet or desktop) to access the full calendar experience."]
        [:a.sd-btn {:href "/app"} "← Back to Home"])]
      [:div.hidden.md:block
       (layout/page-header
        {:title (str year " Calendar")
         :actions [:nav.sd-bar {:aria-label "Calendar year"}
                   [:a {:href (str "/app/calendar/year?year=" (dec year))}
                    (str "← " (dec year))]
                   [:a {:href (str "/app/calendar/year?year=" (inc year))}
                    (str (inc year) " →")]]})
       [:div#calendar-refresh-trigger.hidden
        {:hx-get (str "/app/calendar/year?year=" year)
         :hx-trigger "eventCreated from:body"
         :hx-select "#calendar-content"
         :hx-target "#calendar-content"
         :hx-swap "outerHTML"}]
       [:div.year-calendar.mt-4.overflow-x-auto
        [:div#calendar-content.min-w-max
         {:style {:min-width "max(100%, 45rem)"}}
         (for [month months]
           (calendar-month-row (pot/map-of year month events-by-date)))]]]
      (htmx-modal-container)))))

(defn big-calendar-event-form
  "HTMX fragment: Modal form to create a simple event for a given date.
   Expects query param `date` as YYYY-MM-DD."
  [{:keys [params], :as ctx}]
  (let [date (or (:date params) (str (t/date (t/today))))
        tz   (get-user-time-zone ctx)]
    [:div.form-section.w-full.max-w-md.mx-3
     [:div.flex.items-center.justify-between.mb-2
      [:h3.form-header "Add Event"]
      [:button.sd-btn.sd-btn-icon.sd-btn-sm
       {:type "button",
        :aria-label "Close",
        :title "Close",
        :onclick
        "var m=htmx.find('#bc-modal'); m.innerHTML=''; m.classList.add('hidden');"}
       (icons/x)]]

     (biff/form
      {:id        "bc-event-form",
       :hx-post   "/app/calendar/events",
       :hx-target "#bc-modal",
       :hx-swap   "innerHTML"}

      [:div.text-sm.mb-3
       [:span.opacity-80 "Date: "] [:span.font-mono date]
       [:span.opacity-60 (str " • All-day (" tz ")")]]

      [:div.mb-3
       [:label.form-label {:for "calendar-event-label"} "Label"]
       [:input#calendar-event-label.form-input.w-full
        {:type         "text",
         :name         "calendar-event/label",
         :required     true,
         :autocomplete "off"
         :data-original-value ""}]]

      [:div.mb-3
       [:label.form-label {:for "calendar-event-color-neon"} "Color"]
       [:select#calendar-event-color-neon.form-select.w-full
        {:name "calendar-event/color-neon" :data-original-value "blue"}
        [:option {:value "blue"} "Azure"]
        [:option {:value "cyan"} "Cyan"]
        [:option {:value "green"} "Lime"]
        [:option {:value "violet"} "Violet"]
        [:option {:value "red"} "Pink"]
        [:option {:value "orange"} "Amber"]]]

      ;; Hidden to keep original clicked date if needed later
      [:input {:type "hidden", :name "date", :value date}]
      [:input {:type "hidden", :name "calendar-event/all-day", :value "true"}]

      [:div.flex.justify-end.space-x-2.mt-4
       [:button.form-button-secondary
        {:type "button",
         :onclick
         "var m=htmx.find('#bc-modal'); m.innerHTML=''; m.classList.add('hidden');"}
        "Cancel"]
       [:button.form-button-primary {:type "submit"} "Create"]])]))

(defn big-calendar-create-event!
  [{:keys [session params], :as ctx}]
  (let [kw-key  (fn [k]
                  (cond (keyword? k) k
                        (string? k)  (keyword k)
                        (symbol? k)  (keyword k)
                        :else        k))
        p       (->> params
                     (remove (fn [[k _]] (= (kw-key k) :__anti-forgery-token)))
                     (into {} (map (fn [[k v]] [(kw-key k) v]))))
        user-id     (:uid session)
        label       (some-> (:calendar-event/label p)
                            str/trim)
        color-neon (keyword (:calendar-event/color-neon p "blue"))
        date        (:date p)
        tz          (get-user-time-zone ctx)]
    (cond
      (or (str/blank? label) (str/blank? date))
      (let [error "Label and date are required."]
        (log/warn error)
        [:div.form-section.w-full.max-w-md.mx-3
         [:div.flex.items-center.justify-between.mb-2
          [:h3.form-header "Add Event"]
          [:button.text-secondary.hover:text-primary
           {:type "button",
            :aria-label "Close",
            :onclick
            "var m=htmx.find('#bc-modal'); m.innerHTML=''; m.classList.add('hidden');"}
           (icons/x)]]
         [:div.text-sm.mb-3.text-secondary error]
         (biff/form
          {:hx-get    (str "/app/calendar/event-form?date=" date),
           :hx-target "#bc-modal",
           :hx-swap   "innerHTML"}
          [:button.form-button-secondary "Back"])])

      :else
      (try
        (let [start-str  (str date "T00:00")
                ;; Convert local midnight in user TZ to UTC instant
              zid        (java.time.ZoneId/of (or tz "UTC"))
              start-inst (str->instant! start-str zid)
              event      {:user/id user-id,
                          :calendar-event/label label,
                          :calendar-event/beginning start-inst,
                          :calendar-event/all-day true,
                          :calendar-event/time-zone tz,
                          :calendar-event/color-neon color-neon,
                          :calendar-event/source :gleanmo}]
          (mutations/create-entity! ctx {:entity-key :calendar-event,
                                         :data       event})
            ;; Clear modal content and trigger calendar refresh
          {:status 200, :headers {"content-type" "text/html", "HX-Trigger" "eventCreated"}, :body ""})
        (catch Exception e
          (log/error e "BigCal create-event: submit-tx error")
          (let [error (str "Failed to create event: " (.getMessage e))]
            [:div.form-section.w-full.max-w-md.mx-3
             [:div.flex.items-center.justify-between.mb-2
              [:h3.form-header "Add Event"]
              [:button.text-secondary.hover:text-primary
               {:type "button",
                :aria-label "Close",
                :onclick
                "var m=htmx.find('#bc-modal'); m.innerHTML=''; m.classList.add('hidden');"}
               (icons/x)]]
             [:div.text-sm.mb-3.text-secondary error]
             (biff/form
              {:hx-get    (str "/app/calendar/event-form?date=" date),
               :hx-target "#bc-modal",
               :hx-swap   "innerHTML"}
              [:button.form-button-secondary "Back"])]))))))
