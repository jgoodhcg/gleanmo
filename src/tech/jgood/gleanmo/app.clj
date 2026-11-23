(ns tech.jgood.gleanmo.app
  (:require
   [clojure.string :as str]
   [com.biffweb :as biff]
   [tech.jgood.gleanmo.app.api-tokens :as api-tokens]
   [tech.jgood.gleanmo.app.cronometer :as cronometer]
   [tech.jgood.gleanmo.app.bm-log :as bm-log]
   [tech.jgood.gleanmo.app.boulder :as boulder]
   [tech.jgood.gleanmo.app.boulder-attempt :as boulder-attempt]
   [tech.jgood.gleanmo.app.boulder-problem :as boulder-problem]
   [tech.jgood.gleanmo.app.boulder-session :as boulder-session]
   [tech.jgood.gleanmo.app.calendar :as calendar]
   [tech.jgood.gleanmo.app.calendar-event :as calendar-event]
   [tech.jgood.gleanmo.app.cruddy :as cruddy]
   [tech.jgood.gleanmo.app.dashboards :as dashboards]
   [tech.jgood.gleanmo.app.deferred :as deferred]
   [tech.jgood.gleanmo.app.exercise :as exercise]
   [tech.jgood.gleanmo.app.exercise-line :as exercise-line]
   [tech.jgood.gleanmo.app.exercise-session :as exercise-session]
   [tech.jgood.gleanmo.app.exercise-set :as exercise-set]
   [tech.jgood.gleanmo.app.goals :as goals]
   [tech.jgood.gleanmo.app.habit :as habit]
   [tech.jgood.gleanmo.app.habit-log :as habit-log]
   [tech.jgood.gleanmo.app.mood-log :as mood-log]
   [tech.jgood.gleanmo.app.symptom-episode :as symptom-episode]
   [tech.jgood.gleanmo.app.symptom-log :as symptom-log]
   [tech.jgood.gleanmo.app.location :as location]
   [tech.jgood.gleanmo.app.medication :as medication]
   [tech.jgood.gleanmo.app.medication-history :as med-history]
   [tech.jgood.gleanmo.app.medication-log :as med-log]
   [tech.jgood.gleanmo.app.book-source :as book-source]
   [tech.jgood.gleanmo.app.book :as book]
   [tech.jgood.gleanmo.app.reading-log :as reading-log]
   [tech.jgood.gleanmo.app.meditation :as meditation]
   [tech.jgood.gleanmo.app.meditation-log :as meditation-log]
   [tech.jgood.gleanmo.app.project :as project]
   [tech.jgood.gleanmo.app.project-log :as project-log]
   [tech.jgood.gleanmo.app.task :as task]
   [tech.jgood.gleanmo.app.layout :as layout]
   [tech.jgood.gleanmo.app.shared :as    shared
    :refer [side-bar]]
   [tech.jgood.gleanmo.app.timers :as timers]
   [tech.jgood.gleanmo.app.workout :as workout]
   [tech.jgood.gleanmo.app.overview :as overview]
   [tech.jgood.gleanmo.app.user :as user]
   [tech.jgood.gleanmo.db.queries :as db]
   [tech.jgood.gleanmo.middleware :as mid]
   [tech.jgood.gleanmo.observability :as obs]
   [tech.jgood.gleanmo.schema.meta :as sm]
   [tech.jgood.gleanmo.settings :as settings]
   [tech.jgood.gleanmo.ui :as ui]
   [tech.jgood.gleanmo.ui.icons :as icons]))

(def about-page
  (ui/page
   {:base/title (str "About " settings/app-name)}
   (shared/public-frame
    [:main.max-w-4xl.mx-auto.space-y-4
     (layout/page-header {:title (str "About " settings/app-name)})
     [:p "This app was made with "
      [:a.link {:href "https://biffweb.com"} "Biff"] "."]])))

(def db-viz-supported-types
  #{:user
    :habit
    :habit-log
    :meditation
    :meditation-log
    :bm-log
    :medication
    :medication-log
    :location
    :ical-url
    :calendar-event
    :project
    :project-log
    :book-source
    :book
    :reading-log
    :symptom-episode
    :symptom-log
    :mood-log
    :exercise
    :exercise-session
    :exercise-set
    :exercise-line
    :boulder-session
    :boulder-problem
    :boulder-attempt
    :task
    :goal
    :cruddy})

(defn db-viz
  [{:keys [session biff/db path-params params], :as ctx}]
  (let [user-id          (:uid session)
        {:keys [super-user]} (db/get-user-authz db user-id)
        #_{:clj-kondo/ignore [:shadowed-var]}
        type             (->> path-params
                              :type
                              keyword
                              (conj [])
                              (some db-viz-supported-types))
        default-limit    100
        offset           (if (some? (-> params
                                        :offset))
                           (-> params
                               :offset
                               Integer/parseInt)
                           0)
        limit            (if (some? (-> params
                                        :limit))
                           (-> params
                               :limit
                               Integer/parseInt)
                           default-limit)
        filter-email     (-> params
                             :email)
        all-query        '{:find  [(pull ?entity [*])],
                           :where [[?entity :xt/id ?id]
                                   [?entity ::sm/type type]],
                           :in    [[type email]]}
        email-query      '{:find  [(pull ?entity [*])],
                           :where [[?entity :xt/id ?id]
                                   [?entity ::sm/type type]
                                   [?user :user/email email]
                                   [?entity :user/id ?user]],
                           :in    [[type email]]}
        email-query-user '{:find  [(pull ?entity [*])],
                           :where [[?entity :xt/id ?id]
                                   [?entity ::sm/type type]
                                   [?entity :user/email email]],
                           :in    [[type email]]}
        query            (cond
                           (and (= type :user) (not (str/blank? filter-email)))
                           email-query-user

                           (some? filter-email) email-query

                           :else all-query)]

    (when (not (true? super-user))
      (throw (Exception. "User not authorized for db-viz")))

    (ui/page
     {}
     (side-bar
      ctx
      (layout/page-header {:title "Database Browser"})
      [:div.sd-bar.sd-bar-sm.my-4
       (for [t (-> db-viz-supported-types
                   sort)]
         [:a
          (cond-> {:href (str "/app/db/" (name t) "?offset=0&limit=" limit)}
            (= t type) (assoc :aria-current "page"))
          (name t)])]
      (when (some? type)
          ;; pagination
        [:nav.sd-bar.sd-bar-sm.mt-4.mb-2 {:aria-label "Database pages"}
         [:a
          {:aria-label "Previous page"
           :href (str "/app/db/" (name type)
                      "?offset=" (max 0 (- offset limit))
                      "&limit="  limit)}
          "<-"]
         [:a
          {:aria-label "Next page"
           :href (str "/app/db/" (name type)
                      "?offset=" (+ offset limit)
                      "&limit="  limit)}
          "->"]])
        ;; items
      (if (some? type)
        (let [query-result
              (db/db-viz-query db query type filter-email)
              all-entities
              (->> query-result
                   (map first)
                   (filter #(uuid? (:xt/id %)))
                   (sort-by (juxt ::sm/created-at :user/id :xt/id))
                   (drop offset)
                   (take limit)
                   (map #(into (sorted-map) %)))
              all-attributes
              (->> all-entities
                   (mapcat keys)
                   distinct
                   sort)
              table-rows
              (map (fn [entity]
                     (map (fn [attr]
                            (get entity attr "_"))
                          all-attributes))
                   all-entities)]
          [:div.my-4
           (layout/section-header (str (name type) " entities"))
           [:div.table-container
            [:table.min-w-full.table-fixed {:style {:table-layout "fixed"}}
             [:thead.table-header
              [:tr
               (for [attr all-attributes]
                 [:th.table-header-cell
                  {:key   (str attr),
                   :style {:max-width "250px", :overflow "hidden"}}
                  (str attr)])]]
             [:tbody.table-body
              (map-indexed
               (fn [idx row]
                 [:tr.table-row {:key idx}
                  (for [attr-val row]
                    [:td.table-cell
                     {:style {:max-width "250px", :overflow "hidden"}}
                     (str attr-val)])])
               table-rows)]]]])
        [:div.my-4
         [:span "Unsupported type, must be one of: "
          (str db-viz-supported-types)]])))))

(defn- pwa-install-banner
  []
  [:div#pwa-install-banner.hidden.bg-dark-surface.border.border-dark.rounded-lg.p-4.mb-4.flex.items-center.justify-between
   [:div.flex.items-center.gap-3
    [:span.text-gold.text-xl "⊕"]
    [:div
     [:span.font-semibold "Install Gleanmo"]
     [:div {:data-pwa-android ""}
      [:button.text-gold.underline.ml-1
       {:onclick "window.__pwaPrompt()"}
       "Add to home screen"]]
     [:div.hidden.text-sm.text-gray-400 {:data-pwa-ios ""}
      "Tap Share → Add to Home Screen"]]]
   [:button.text-gray-400.hover:text-white.ml-4
    {:onclick "window.__pwaDismiss()"
     :aria-label "Dismiss"}
    (icons/x)]])

(defn- home-page
  [ctx body]
  (ui/page
   ctx
   (layout/page-shell
    ctx {:width :normal}
    (pwa-install-banner)
    body)))

(def root
  "GET /app — the home shell, or with `?full=1` the computed page (see
   `app/deferred.clj`)."
  (deferred/handler
   {:shell #(home-page % (overview/overview-shell %))
    :full  #(home-page % (overview/overview-full %))}))

(defn log-hub
  "The 'log something' primary surface (see shared/primary-surfaces).

   On mobile the tab bar needs a real destination for logging rather than a
   sheet, and on desktop this gives the same frequency-ordered set one click
   from anywhere. Pure links over the shared `quick-action-items`, so it adds
   no queries and can't drift from the sidebar."
  [ctx]
  (let [show-bm-logs (:show-bm-logs (db/resolve-user-settings ctx))]
    (ui/page
     ctx
     (layout/page-shell
      ctx {:width :normal}
      (layout/page-header {:title "Log something"})
      [:div.grid.grid-cols-1.sm:grid-cols-2.gap-x-4.gap-y-1
       (for [{:keys [label href] :as item} (shared/visible-quick-actions show-bm-logs)]
         [:a.flex.min-h-11.items-center.gap-3.rounded-lg.px-2.py-2.text-base.no-underline.hover:bg-sd-row.focus-visible:outline.focus-visible:outline-2.focus-visible:outline-sd-a1
          {:key href, :href href}
          (shared/quick-action-icon item {:class "w-5 h-5 text-sd-a2t"})
          [:span label]])]))))

(defn- more-page
  "Show the shared app menu as a page reachable from the phone navigation."
  [ctx]
  (ui/page
   ctx
   (layout/page-shell
    ctx {:width :narrow}
    (layout/page-header {:title "More"})
    (shared/navigation-menu ctx {:class "sd-more-menu flex flex-col gap-1"}))))

(defn- super-user?
  [db user-id]
  (true? (:super-user (db/get-user-authz db user-id))))

(def window-options
  [{:label "1 minute", :dur (java.time.Duration/ofMinutes 1)}
   {:label "5 minutes", :dur (java.time.Duration/ofMinutes 5)}
   {:label "15 minutes", :dur (java.time.Duration/ofMinutes 15)}
   {:label "30 minutes", :dur (java.time.Duration/ofMinutes 30)}
   {:label "45 minutes", :dur (java.time.Duration/ofMinutes 45)}
   {:label "1 hour", :dur (java.time.Duration/ofHours 1)}
   {:label "3 hours", :dur (java.time.Duration/ofHours 3)}
   {:label "6 hours", :dur (java.time.Duration/ofHours 6)}
   {:label "12 hours", :dur (java.time.Duration/ofHours 12)}
   {:label "24 hours", :dur (java.time.Duration/ofHours 24)}
   {:label "7 days", :dur (java.time.Duration/ofDays 7)}
   {:label "All time", :dur nil}])

(defn- now-inst [] (java.time.Instant/now))

(defn load-performance-history
  [db instance-id {:keys [dur]}]
  (let [doc-id  (keyword "performance-report" instance-id)
        history (db/entity-history-desc db doc-id)
        cutoff  (when dur (.minus (now-inst) dur))]
    (->> history
         (keep (fn [{:keys [xtdb.api/doc xtdb.api/tx-time]}]
                 (let [generated (:performance-report/generated-at doc)
                       include?  (or (nil? cutoff)
                                     (and generated
                                          (not (.isBefore generated cutoff))))]
                   (when include?
                     {:doc doc, :generated generated, :tx-time tx-time})))))))

(defn format-duration
  [nanos]
  (cond
    (nil? nanos)   "0ns"
    (>= nanos 1e9) (format "%.2fs" (/ nanos 1e9))
    (>= nanos 1e6) (format "%.2fms" (/ nanos 1e6))
    (>= nanos 1e3) (format "%.2fµs" (/ nanos 1e3))
    :else          (str nanos "ns")))

(defn aggregate-metric
  [existing metrics]
  (let [n-a     (:n existing 0)
        n-b     (:n metrics 0)
        sum-a   (:sum existing 0.0)
        sum-b   (:sum metrics 0.0)
        n       (+ n-a n-b)
        sum     (+ sum-a sum-b)
        min-val (cond
                  (and (:min existing) (:min metrics)) (min (:min existing)
                                                            (:min metrics))
                  (:min existing) (:min existing)
                  :else (:min metrics))
        max-val (cond
                  (and (:max existing) (:max metrics)) (max (:max existing)
                                                            (:max metrics))
                  (:max existing) (:max existing)
                  :else (:max metrics))]
    {:n    n,
     :sum  sum,
     :mean (if (pos? n) (/ sum n) 0),
     :min  min-val,
     :max  max-val}))

(defn aggregate-route
  [route-acc {:keys [clock stats]}]
  (let [total (+ (:clock-total route-acc 0) (get-in clock [:total] 0))
        aggregated-stats (reduce-kv
                          (fn [acc pid metrics]
                            (update acc pid aggregate-metric metrics))
                          (:stats route-acc {})
                          stats)]
    {:clock-total total,
     :stats       aggregated-stats}))

(defn merge-pstats
  [entries]
  (reduce
   (fn [acc {:keys [doc]}]
     (reduce-kv
      (fn [acc2 route data]
        (update acc2 route aggregate-route data))
      acc
      (:performance-report/pstats doc)))
   {}
   entries))

(defn id->label
  [id]
  (cond
    (instance? clojure.lang.Named id) (name id)
    (string? id) id
    :else (pr-str id)))

(defn build-summary
  [_ {:keys [clock-total stats]}]
  (let [header (format "%-55s %8s %10s %10s %10s %10s"
                       "Span" "Calls"
                       "Mean" "Total"
                       "Min"  "Max")
        lines  #_{:clj-kondo/ignore [:shadowed-var]}
        (for [[pid {:keys [n mean sum min max]}] stats]
          (format "%-55s %8d %10s %10s %10s %10s"
                  (id->label pid)
                  n
                  (format-duration mean)
                  (format-duration sum)
                  (format-duration min)
                  (format-duration max)))]
    (str/join "\n"
              (concat [header]
                      lines
                      [(str "Clock total: " (format-duration clock-total))]))))

(defn persist-performance-snapshot
  [{:keys [session biff/db], :as ctx}]
  (let [user-id (:uid session)]
    (if-not (super-user? db user-id)
      (ui/page
       {:status 403}
       (side-bar
        ctx
        [:div.max-w-xl.mx-auto.space-y-4
         (layout/page-header {:title "Access Restricted"})
         [:p "This action is limited to super users."]]))
      (let [result (obs/persist-instance-snapshot! ctx)
            status (if result "ok" "empty")]
        {:status  303,
         :headers {"location" (str "/app/monitoring/performance?persist="
                                   status)}}))))

(defn db-scan-diagnostics
  "Super-user page: uncontended, sequential per-type index scan timings and
   row counts for the current user. Isolates raw scan cost from the parallel
   contention and doc fetches seen in request profiles."
  [{:keys [session biff/db], :as ctx}]
  (let [user-id (:uid session)]
    (if-not (super-user? db user-id)
      (ui/page
       {:status 403}
       (side-bar
        ctx
        [:div.max-w-xl.mx-auto.space-y-4
         (layout/page-header {:title "Access Restricted"})
         [:p
          "This page is limited to super users. Contact an administrator if you need access."]]))
      (let [results (db/scan-diagnostics
                     db
                     user-id
                     overview/recent-activity-types
                     overview/recent-activity-order-keys)]
        (ui/page
         {}
         (side-bar
          ctx
          [:div.max-w-3xl.mx-auto.space-y-6
           (layout/page-header {:title "DB Scan Diagnostics"})
           [:p.text-sm.text-gray-400
            "Sequential index-only scans (no document pulls), scoped to your user. Run while the instance is otherwise idle to see uncontended cost."]
           [:table.w-full.text-sm
            [:thead
             [:tr.text-left.text-gray-400.uppercase.text-xs
              [:th.py-2 "Entity type"]
              [:th.py-2.text-right "Rows"]
              [:th.py-2.text-right "Scan ms"]
              [:th.py-2.text-right "µs/row"]]]
            [:tbody
             (for [{:keys [type rows ms]} (sort-by :ms > results)]
               [:tr.border-t.border-dark {:key type}
                [:td.py-2.font-mono type]
                [:td.py-2.text-right.font-mono (str rows)]
                [:td.py-2.text-right.font-mono (format "%.1f" ms)]
                [:td.py-2.text-right.font-mono
                 (if (pos? rows)
                   (format "%.1f" (/ (* 1000.0 ms) rows))
                   "—")]])]]]))))))

(defn performance-instance-dashboard
  [{:keys [session biff/db params], :as ctx}]
  (let [user-id (:uid session)]
    (if-not (super-user? db user-id)
      (ui/page
       {:status 403}
       (side-bar
        ctx
        [:div.max-w-xl.mx-auto.space-y-4
         (layout/page-header {:title "Access Restricted"})
         [:p
          "This page is limited to super users. Contact an administrator if you need access."]]))
      (let [selected-label   (or (:window params) "1 hour")
            persist-status   (:persist params)
            live-doc         (obs/current-metrics)
            live-merged      (when live-doc
                               (merge-pstats [{:doc live-doc}]))
            window           (some #(when (= (:label %) selected-label) %)
                                   window-options)
            instance-id      (obs/current-instance-id)
            all-history      (load-performance-history db
                                                       instance-id
                                                       {:dur nil})
            entries          (if (:dur window)
                               (load-performance-history db instance-id window)
                               all-history)
            merged-stats     (merge-pstats entries)
            latest-doc       (some-> entries
                                     first
                                     :doc)
            latest-generated (some-> entries
                                     first
                                     :generated)]
        (ui/page
         {}
         (side-bar
          ctx
          [:div.max-w-5xl.mx-auto.space-y-6
           (layout/page-header {:title "Performance Dashboard (This Instance)"})
           (when persist-status
             [:div.bg-dark-surface.border.border-dark.rounded.px-4.py-3.text-sm
              (case persist-status
                "ok"    "Snapshot persisted and profiler reset."
                "empty" "No metrics were available to persist."
                persist-status)])
           [:div.grid.grid-cols-1.md:grid-cols-4.gap-4
            [:div.bg-dark-surface.p-4.rounded
             [:dt.text-xs.text-gray-400.uppercase "Instance"]
             [:dd.font-mono.break-all (str instance-id)]]
            [:div.bg-dark-surface.p-4.rounded
             [:dt.text-xs.text-gray-400.uppercase "Git SHA"]
             [:dd.font-mono
              (or (:performance-report/git-sha latest-doc) "unknown")]]
            [:div.bg-dark-surface.p-4.rounded
             [:dt.text-xs.text-gray-400.uppercase "Total Snapshots"]
             [:dd.font-mono (str (count all-history))]]
            [:div.bg-dark-surface.p-4.rounded
             [:dt.text-xs.text-gray-400.uppercase "Latest Snapshot"]
             [:dd.font-mono
              (or (some-> (:performance-report/generated-at latest-doc)
                          str)
                  "n/a")]]]
           (biff/form
            {:method "post",
             :action "/app/monitoring/performance",
             :class  "inline-block"}
            [:button.form-button-primary {:type "submit"}
             "Persist & Reset Metrics"])

           [:section.space-y-4
            (layout/section-header "Live Metrics (since last persist)")
            (if (and live-doc (seq live-merged))
              (let [generated (:performance-report/generated-at live-doc)]
                (into
                 [:div.space-y-4
                  [:p.text-sm.text-gray-400
                   (str "Snapshot taken at "
                        (or (some-> generated
                                    str)
                            "n/a")
                        ".")]]
                 (for [[k aggregated] (sort-by (comp id->label first)
                                               live-merged)]
                   [:article.bg-dark-surface.p-4.rounded
                    [:h2.font-mono.text-sm.mb-2 (id->label k)]
                    [:pre.text-xs.whitespace-pre-wrap
                     (build-summary k aggregated)]])))
              [:p.text-sm.text-gray-500 "No live metrics captured yet."])]

           [:form.mb-4 {:method "get"}
            [:label.form-label {:for "performance-window"} "Window"]
            [:select#performance-window.form-select
             {:name     "window",
              :onchange "this.form.submit()"}
             (for [{:keys [label]} window-options]
               [:option
                {:value    label,
                 :selected (= label selected-label)}
                label])]]
           [:div.grid.grid-cols-1.md:grid-cols-3.gap-4
            [:div.bg-dark-surface.p-4.rounded
             [:dt.text-xs.text-gray-400.uppercase "Window"]
             [:dd.font-mono selected-label]]
            [:div.bg-dark-surface.p-4.rounded
             [:dt.text-xs.text-gray-400.uppercase "Snapshots in Window"]
             [:dd.font-mono (str (count entries))]]
            [:div.bg-dark-surface.p-4.rounded
             [:dt.text-xs.text-gray-400.uppercase "Latest in Window"]
             [:dd.font-mono
              (or (some-> latest-generated
                          str)
                  "n/a")]]]
           (if (seq merged-stats)
             (for [[k aggregated] (sort-by (comp id->label first)
                                           merged-stats)]
               [:article.bg-dark-surface.p-4.rounded
                [:h2.font-mono.text-sm.mb-2 (id->label k)]
                [:pre.text-xs.whitespace-pre-wrap
                 (build-summary k aggregated)]])
             [:p.text-sm.text-gray-400
              "No metrics captured in this window."])]))))))

(def module
  {:static {"/about/" about-page},
   :routes ["/app" {:middleware [mid/wrap-signed-in mid/wrap-user-settings]}

            cruddy/crud-routes
            calendar-event/crud-routes
            habit/crud-routes
            habit-log/crud-routes
            habit-log/viz-routes
            ;; ical-url/crud-routes
            location/crud-routes
            meditation/crud-routes
            meditation-log/crud-routes
            meditation-log/viz-routes
            bm-log/crud-routes
            bm-log/viz-routes
            medication/crud-routes
            med-log/crud-routes
            med-log/viz-routes
            book-source/crud-routes
            book/crud-routes
            reading-log/crud-routes
            reading-log/viz-routes
            reading-log/timer-routes
            project/crud-routes
            project-log/crud-routes
            project-log/viz-routes
            project-log/timer-routes
            meditation-log/timer-routes
            symptom-episode/crud-routes
            symptom-log/crud-routes
            symptom-log/viz-routes
            mood-log/crud-routes
            mood-log/viz-routes
            exercise/crud-routes
            exercise-session/crud-routes
            exercise-session/viz-routes
            exercise-set/crud-routes
            exercise-line/crud-routes
            boulder-session/crud-routes
            boulder-session/viz-routes
            boulder-problem/crud-routes
            boulder-attempt/crud-routes
            task/crud-routes
            task/routes
            goals/crud-routes

            ;; Goals dashboard and editor
            goals/routes

            ;; Dashboard routes
            dashboards/routes

            ;; Timers
            timers/routes

            ;; Workout flow
            workout/routes

            ;; Bouldering flow
            boulder/routes

            ;; Main app and DB visualization
            ["/overview/stats" {:get overview/stats-fragment}]
            ["/overview/events" {:get overview/upcoming-events-fragment}]
            ["" {:get root}]
            ["/log" {:get log-hub}]
            ["/more" {:get more-page}]

            ["/db" {:get db-viz}]
            ["/db/:type" {:get db-viz}]
            ["/monitoring/performance"
             {:get  performance-instance-dashboard,
              :post persist-performance-snapshot}]
            ["/monitoring/db" {:get db-scan-diagnostics}]

            ;; user
            ["/my-user" {:get user/my-user}]
            api-tokens/routes
            cronometer/routes
            ["/users"
             {:middleware [mid/wrap-user-authz],
              :post       user/create!}]
            ["/users/:id"
             {:middleware [mid/wrap-user-authz],
              :get        user/view,
              :post       user/edit!}]
            ["/users/:id/edit"
             {:middleware [mid/wrap-user-authz],
              :get        user/edit-form}]
            ["/users/:id/verify-email"
             {:middleware [mid/wrap-user-authz],
              :post       user/verify-email!}]
            ["/users/:id/cancel-email-change"
             {:middleware [mid/wrap-user-authz],
              :post       user/cancel-email-change!}]

            ;; Settings endpoints
            ["/users/:id/settings/turn-off-sensitive"
             {:middleware [mid/wrap-user-authz],
              :post       user/turn-off-sensitive!}]
            ["/users/:id/settings/turn-off-archived"
             {:middleware [mid/wrap-user-authz],
              :post       user/turn-off-archived!}]
            ["/users/:id/settings/turn-off-bm-logs"
             {:middleware [mid/wrap-user-authz],
              :post       user/turn-off-bm-logs!}]

            ;;
            ;; data viz
            ;;

            ["/stats/habit-patterns" {:get habit-log/habit-dates}]
            ["/stats/meditation"
             {:get  meditation-log/meditation-stats,
              :post meditation-log/meditation-stats}]
            ["/stats/bm" {:get bm-log/bm-stats}]
            ["/stats/medication-history"
             {:get med-history/medication-history-page}]

            ;; Calendar views
            ["/calendar/year" {:get calendar/year-calendar}]
            ["/calendar/event-form" {:get calendar/big-calendar-event-form}]
            ["/calendar/events" {:post calendar/big-calendar-create-event!}]
            ;;
            ]})
