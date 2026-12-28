(ns tech.jgood.gleanmo.app.timers
  (:require
   [clojure.string :as str]
   [com.biffweb :as biff]
   [tech.jgood.gleanmo.app.deferred :as deferred]
   [tech.jgood.gleanmo.app.layout :as layout]
   [tech.jgood.gleanmo.app.shared :as shared :refer [get-user-time-zone]]
   [tech.jgood.gleanmo.db.mutations :as mutations]
   [tech.jgood.gleanmo.db.queries :as queries]
   [tech.jgood.gleanmo.schema.utils :as schema-utils]
   [tech.jgood.gleanmo.timer.routes :as timer-routes]
   [tech.jgood.gleanmo.ui :as ui]
   [tech.jgood.gleanmo.ui.icons :as icons]
   [tick.core :as t]))

(def timer-entities
  "List of entities that support timer functionality"
  [{:entity-key :project-log
    :entity-str "project-log"
    :display-name "Projects"
    :description "Track time spent working on projects"
    :route "/app/timer/project-log"}
   {:entity-key :meditation-log
    :entity-str "meditation-log"
    :display-name "Meditation"
    :description "Log focused meditation sessions"
    :route "/app/timer/meditation-log"}
   {:entity-key :reading-log
    :entity-str "reading-log"
    :display-name "Reading"
    :description "Track time spent reading books"
    :route "/app/timer/reading-log"}])

(def timer-entity-configs
  "Timer entities paired with their derived timer configs. Deref'd lazily so
   config derivation runs after all schemas are loaded."
  (delay
    (mapv (fn [{:keys [entity-key entity-str] :as entity-meta}]
            (assoc entity-meta
                   :config (timer-routes/timer-config {:entity-key entity-key
                                                       :entity-str entity-str})))
          timer-entities)))

(defn- parent-label-key
  [config]
  (schema-utils/entity-attr-key (:parent-entity-key config) "label"))

(defn- fetch-section
  "Fetch the per-type data the workspace needs. The active-timers poll
   fragment (include-recent unset) skips recent logs and only fetches parents
   for types that have a running timer to label."
  [ctx {:keys [config] :as entity-meta} & {:keys [include-recent]}]
  (let [active  (vec (timer-routes/fetch-active-timers ctx config))
        parents (when (or include-recent (seq active))
                  (vec (queries/all-for-user-query (:parent-query config) ctx)))]
    (assoc entity-meta
           :parents parents
           :active  active
           :recent  (when include-recent
                      (vec (timer-routes/fetch-completed-logs ctx config 5))))))

(defn- combined-active-section
  "All running timers across types, wrapped for the HTMX poll that keeps
   elapsed times moving and picks up timers started or stopped on another
   device (see `shared/live-refresh-trigger`). Every action that changes
   these cards navigates, so the poll is the only reason this needs an
   endpoint of its own."
  [ctx sections locations]
  (let [cards (for [{:keys [config parents active]} sections
                    timer active]
                ^{:key (:xt/id timer)}
                (timer-routes/active-timer-card timer parents ctx config
                                                :redirect-target "/app/timers"
                                                :locations locations))]
    [:div
     {:id "active-timers-section"
      :hx-get "/app/timers/active"
      :hx-trigger shared/live-refresh-trigger
      :hx-swap "outerHTML"}
     (if (seq cards)
       [:div.space-y-4 cards]
       [:p.text-sm.text-gray-400 "Nothing running."])]))

(defn- latest-instant-by-parent
  "Map of parent id to the most recent log beginning across active and recent
   logs of every type — the recency signal for start-row ordering."
  [sections]
  (reduce
   (fn [acc {:keys [config active recent]}]
     (let [rel-key (:relationship-key config)
           beg-key (:beginning-key config)]
       (reduce (fn [acc log]
                 (let [parent-id (get log rel-key)
                       beginning (get log beg-key)]
                   (if (and parent-id
                            beginning
                            (or (nil? (get acc parent-id))
                                (t/> beginning (get acc parent-id))))
                     (assoc acc parent-id beginning)
                     acc)))
               acc
               (concat active recent))))
   {}
   sections))

(def ^:private start-row-preview-count
  "How many start rows stay visible when the filter is empty. Every row is
   still in the DOM — the filter is client-side — so this only trims the
   resting height of a list that spans every parent across all timer types.
   Typing reveals the full set."
  5)

(defn- start-row
  "One filterable row in the search-to-start list. The Start button submits
   the surrounding form to its own entity's endpoint via formaction, carrying
   the parent id as the button value — so the shared location picker rides
   along with every start.

   Deliberately dense: the list spans every parent across all three types and
   the filter is the primary way in, so rows are single-line and quiet rather
   than card-like."
  [{:keys [parent config label]}]
  [:div.flex.min-h-11.items-center.justify-between.gap-2.px-1.py-2
   {:data-filter-text label}
   [:div.flex.items-center.gap-2.min-w-0
    (icons/entity-icon (:entity-key config) {:class "w-4 h-4 shrink-0 text-sd-a2t"})
    [:span.text-sm.text-sd-ink.truncate label]]
   [:button.sd-btn.sd-btn-sm.shrink-0
    {:type "submit"
     :formaction (str "/app/timers/start/" (:entity-str config))
     :name "parent-id"
     :value (str (:xt/id parent))}
    "Start"]])

(defn- location-usage
  "Latest log beginning per location across all sections' active and recent
   logs, plus the overall most recent location — the default start selection."
  [sections]
  (reduce
   (fn [acc {:keys [config active recent]}]
     (let [loc-key (schema-utils/entity-field-key (:entity-str config)
                                                  "location-id")
           beg-key (:beginning-key config)]
       (reduce
        (fn [acc log]
          (let [location  (get log loc-key)
                beginning (get log beg-key)]
            (if-not (and location beginning)
              acc
              (cond-> (update-in acc
                                 [:latest-by-location location]
                                 (fn [prev]
                                   (if (or (nil? prev) (t/> beginning prev))
                                     beginning
                                     prev)))
                (or (nil? (:latest-at acc)) (t/> beginning (:latest-at acc)))
                (assoc :latest-location location :latest-at beginning)))))
        acc
        (concat active recent))))
   {:latest-by-location {}}
   sections))

(defn- current-location-picker
  "Global current-location control: a Choices select that persists on change
   (offering to relocate running timers) and rides along with every start via
   the form attribute. Options are ordered by recency of use (Choices keeps
   DOM order); the persisted setting is preselected."
  [locations {:keys [latest-by-location]} current-location]
  (when (seq locations)
    (let [ordered (sort-by (fn [{id :xt/id, label :location/label}]
                             (let [label* (str/lower-case (or label ""))]
                               (if-let [used-at (get latest-by-location id)]
                                 [0 (- (t/long used-at)) label*]
                                 [1 0 label*])))
                           locations)]
      [:div.space-y-2
       [:div.sd-input-with-icon
        (icons/map-pin {:class "sd-input-cap-icon"})
        [:select#start-location-select.form-select.w-full
         {:name "location-id"
          :form "start-timer-form"
          :aria-label "Current location"
          :data-enhance "choices"
          :hx-post "/app/timers/current-location"
          :hx-trigger "change"
          :hx-target "#relocate-prompt"
          :hx-swap "innerHTML"}
         (timer-routes/location-options ordered current-location
                                        :include-empty true)]]
       [:div#relocate-prompt]])))

(defn- relocate-prompt
  "Confirmation offered when the current location changes while timers run:
    end them all at this instant and start continuations at the new location.

    `origin` is the one location every running timer sits at, or nil when
    they span several locations or have none. When present the copy names
    both places (\"from Desk to Quiet Room\"); otherwise it falls back to
    \"where it is\". It is dropped when it is the destination, since \"from
    Desk to Desk\" says nothing.

    The copy never says \"here\". The setting is saved before this renders,
    so the picker above already shows the new location, and \"Keep it
    running here\" read as the destination — the opposite of what that
    button does. An earlier label (\"Restart here\") read as \"start over
    from zero\", which is the one thing this action does not do. The last
    sentence covers what dismiss leaves in place: the new current location,
    and with it the location of every later start."
  [location active-count origin]
  (let [to     (or (:location/label location) "Unnamed")
        from   (when (and origin
                          (not= (:xt/id origin) (:xt/id location)))
                 (or (:location/label origin) "Unnamed"))
        plural (< 1 active-count)
        obj    (if plural "them" "it")
        noun   (if plural "segments" "segment")]
    [:div.border-2.border-sd-a1.rounded-xl.p-3.space-y-3
     [:div.space-y-1
      [:p.text-sm.text-gray-200
       (str "Move " active-count " running timer" (when plural "s") " "
            (when from (str "from " from " "))
            "to " to "?")]
      [:p.text-xs.text-gray-400
       (str "The " (if from (str noun " at " from) (str "current " noun))
            (if plural
              " end now and new ones start at "
              " ends now and a new one starts at ")
            to
            ". No elapsed time is lost. New timers start at " to " either way.")]]
     [:div.flex.flex-wrap.items-center.gap-3
      ;; A plain form post, like Start and End Session: the handler writes and
      ;; 303s back to this page, so the whole page re-renders from a fresh db
      ;; snapshot. Safe to nest — #relocate-prompt is a sibling of the start
      ;; form, not inside it.
      (biff/form
       {:action "/app/timers/relocate"}
       [:input {:type "hidden" :name "location-id" :value (str (:xt/id location))}]
       [:button.sd-btn.sd-btn-primary
        {:type "submit"}
        (str "Move " obj " to " to)])
      [:button.sd-btn
       {:type "button"
        :onclick "document.getElementById('relocate-prompt').innerHTML = '';"}
       (str "Leave " obj " "
            (if from
              (str "at " from)
              (if plural "where they are" "where it is")))]]]))

(defn- create-parent-links
  "Buttons to create parents via the CRUD new-form, returning here after."
  [sections]
  (let [redirect (java.net.URLEncoder/encode "/app/timers" "UTF-8")]
    [:div.flex.flex-wrap.gap-3
     (for [{:keys [entity-key config]} sections]
       (let [parent-str (:parent-entity-str config)]
         ^{:key entity-key}
         [:a.inline-flex.items-center.gap-2.sd-btn.sd-btn-sm
          {:href (str "/app/crud/form/" parent-str "/new?redirect=" redirect)}
          (icons/entity-icon entity-key)
          [:span (str "New " parent-str)]]))]))

(defn- search-to-start-section
  "One text input filtering a single list of all parent entities across types.
   Empty-filter order: recently-timed first, remainder alphabetical, trimmed
   to `start-row-preview-count` until the user types. The current-location
   picker sits above the filter, associated with the start form via the form
   attribute, so every Start posts the visible location; the filter input
   belongs to no form to avoid implicit submission. Types with no parents yet
   get create links so the page is never a dead end."
  [sections locations current-location]
  (let [recency (latest-instant-by-parent sections)
        rows    (->> (for [{:keys [config] :as section} sections
                           parent (:parents section)]
                       {:parent    parent
                        :config    config
                        :label     (or (get parent (parent-label-key config))
                                       "Unnamed")
                        :recent-at (get recency (:xt/id parent))})
                     (sort-by (fn [{:keys [recent-at label]}]
                                (if recent-at
                                  [0 (- (t/long recent-at)) (str/lower-case label)]
                                  [1 0 (str/lower-case label)]))))
        missing (filter #(empty? (:parents %)) sections)]
    [:div.space-y-3
     (when (seq rows)
       (current-location-picker locations (location-usage sections) current-location))
     (when (seq rows)
       [:input.form-input.w-full
        {:type "search"
         :placeholder "Type to filter…"
         :aria-label "Filter timers"
         :data-filter-list "#start-timer-list"
         :data-filter-empty-limit (str start-row-preview-count)}])
     (when (seq rows)
       (biff/form
        {:id     "start-timer-form"
         :action "/app/timers"
         :class  "space-y-3"}
        [:input {:type "hidden" :name "redirect" :value "/app/timers"}]
        [:div#start-timer-list.space-y-1
         (for [{:keys [parent config] :as row} rows]
           ^{:key (str (:entity-str config) "-" (:xt/id parent))}
           (start-row row))
         ;; Filled in by the filter JS with the count it collapsed away.
         [:p.text-xs.text-gray-500.pt-1.hidden {:data-filter-more "true"}]]))
     (when (seq missing)
       [:div.space-y-2
        [:p.text-gray-400
         (if (seq rows)
           "Nothing to time in some categories yet:"
           "Nothing to time yet — create one first:")]
        (create-parent-links missing)])]))

(defn- combined-recent-logs
  "Last ~5 completed logs across types as edit links returning here."
  [ctx sections]
  (let [tz        (t/zone (or (get-user-time-zone ctx) "UTC"))
        formatter (java.time.format.DateTimeFormatter/ofPattern "MMM d, h:mm a")
        redirect  (java.net.URLEncoder/encode "/app/timers" "UTF-8")
        rows      (->> sections
                       (mapcat
                        (fn [{:keys [config parents recent]}]
                          (let [label-key (parent-label-key config)
                                labels    (into {}
                                                (map (juxt :xt/id #(get % label-key)))
                                                parents)]
                            (for [log recent]
                              {:log         log
                               :config      config
                               :parent-name (or (get labels
                                                     (get log (:relationship-key config)))
                                                "Unknown")}))))
                       (sort-by #(t/long (get-in % [:log (:beginning-key (:config %))])) >)
                       (take 5))]
    (if (seq rows)
      [:div.space-y-1
       (for [{:keys [log config parent-name]} rows]
         (let [{:keys [entity-str beginning-key end-key]} config
               duration    (timer-routes/log-duration-seconds log beginning-key end-key)
               start-local (t/in (get log beginning-key) tz)
               edit-url    (str "/app/crud/form/" entity-str "/edit/" (:xt/id log)
                                "?redirect=" redirect)]
           ^{:key (:xt/id log)}
           [:a.flex.min-h-11.items-center.justify-between.gap-2.rounded.px-1.py-2.no-underline.hover:bg-sd-row.focus-visible:outline.focus-visible:outline-2.focus-visible:outline-sd-a1
            {:href edit-url}
            [:div.flex.items-center.gap-2.min-w-0
             (icons/entity-icon (:entity-key config) {:class "w-4 h-4 shrink-0 text-sd-a2t"})
             [:div.min-w-0
              [:span.text-sm.text-sd-ink parent-name]
              [:span.text-xs.sd-time-meta.ml-2
               (str (t/format formatter start-local))]]]
            [:span.text-sm.text-sd-a3t.sd-num.shrink-0
             (when duration (timer-routes/format-duration duration))]]))]
      [:p.text-sm.text-gray-400 "No completed logs yet."])))

(defn- per-type-links
  "Footer links to the per-entity pages, which keep today-stats and the
   longer recent-log lists."
  [sections]
  [:div.flex.flex-wrap.gap-4.pt-2
   (for [{:keys [entity-key route display-name]} sections]
     ^{:key entity-key}
     [:a.link.inline-flex.items-center.gap-2 {:href route}
      (icons/entity-icon entity-key)
      [:span (str display-name " stats →")]])])

(defn- start-list-skeleton
  "The start list in outline: the filter box and a few dense rows."
  []
  [:div (deferred/skeleton-attrs "start-timer-section")
   [:div.space-y-3
    [:div.h-10.w-full.rounded-full.bg-sd-row]
    [:div.space-y-1
     (for [i (range start-row-preview-count)
           :let [delay (deferred/pulse-delay i)]]
       [:div.flex.min-h-11.items-center.justify-between.gap-2.px-1.py-2
        {:key i}
        [:div.flex.items-center.gap-2
         [:div.h-4.w-4.rounded.bg-dark-border.animate-pulse {:style delay}]
         [:div.h-4.rounded.bg-dark-border.animate-pulse
          {:style delay :class (if (even? i) "w-40" "w-28")}]]
        [:div.h-6.w-12.rounded.bg-dark-border.animate-pulse.opacity-60 {:style delay}]])]]])

(defn- recent-logs-skeleton
  []
  [:div (deferred/skeleton-attrs "recent-logs-section")
   [:div.space-y-1
    (for [i (range 3)
          :let [delay (deferred/pulse-delay i)]]
      [:div.flex.min-h-11.items-center.justify-between.gap-2.px-1.py-2
       {:key i}
       [:div.flex.items-center.gap-2
        [:div.h-4.w-4.rounded.bg-dark-border.animate-pulse {:style delay}]
        [:div.h-4.w-48.rounded.bg-dark-border.animate-pulse {:style delay}]]
       [:div.h-4.w-12.rounded.bg-dark-border.animate-pulse.opacity-60 {:style delay}]])]])

(defn- workspace
  "Unified timer workspace: every running timer across types, search-to-start
   for any parent entity, and combined recent logs.

   The shell (`full?` false) shows the running timers at once. The start list
   waits for `?full=1` with the recent logs, because its order comes from them
   — rendering it early would reshuffle it under the user's cursor."
  [ctx full?]
  (let [sections  (mapv #(fetch-section ctx % :include-recent full?)
                        @timer-entity-configs)
        locations (timer-routes/fetch-locations ctx)]
    (ui/page
     ctx
     (layout/page-shell
      ctx {:width :normal}
      (layout/page-header {:title [:span.inline-flex.items-center.gap-2
                                   (icons/timer {:class "w-6 h-6"})
                                   "Timers"]})

      [:div.space-y-3
       (layout/section-header "ACTIVE TIMERS")
       (combined-active-section ctx sections locations)]

      [:div.space-y-3
       (layout/section-header "START TIMER")
       (if full?
         [:div#start-timer-section
          (search-to-start-section sections locations
                                   (timer-routes/current-location-id ctx))]
         (start-list-skeleton))]

      [:div.space-y-3
       (layout/section-header "RECENT LOGS")
       ;; Id is a stable anchor for tests: these edit links look identical to
       ;; the active cards' edit links without a scope to distinguish them.
       (if full?
         [:div#recent-logs-section (combined-recent-logs ctx sections)]
         (recent-logs-skeleton))]

      (per-type-links sections)
      (when-not full?
        (deferred/loader ctx {:region-ids ["start-timer-section"
                                           "recent-logs-section"]}))))))

(def timer-workspace
  "GET /app/timers — running timers at once, the start list and recent logs
   from `?full=1` (see `deferred`)."
  (deferred/handler {:shell #(workspace % false)
                     :full  #(workspace % true)}))

(defn active-timers-fragment
  "HTMX fragment refreshing all running timers across types."
  [ctx]
  (let [sections  (mapv #(fetch-section ctx %) @timer-entity-configs)
        locations (when (some (comp seq :active) sections)
                    (timer-routes/fetch-locations ctx))]
    {:status 200
     :headers {"Content-Type" "text/html"}
     :body (ui/fragment (combined-active-section ctx sections locations))}))

(defn- with-timer-config
  "Validate the entity segment against the registered timer entities, then
   call handler with its derived config."
  [ctx handler]
  (let [entity-str  (get-in ctx [:path-params :entity-str])
        entity-meta (first (filter #(= entity-str (:entity-str %))
                                   @timer-entity-configs))]
    (if entity-meta
      (handler ctx (:config entity-meta))
      {:status 404
       :headers {"Content-Type" "text/plain"}
       :body "Unknown timer entity"})))

(defn start-timer!
  "Direct-start endpoint for the workspace and per-entity start buttons."
  [ctx]
  (with-timer-config ctx timer-routes/start-timer))

(defn- active-timer-location-ids
  "The location id of every running timer across types, one entry per timer,
    so the count is the number of running timers. An entry is nil when the
    entity has no location field or the log has none set."
  [ctx]
  (vec (for [{:keys [config]} @timer-entity-configs
             :let [loc-key (schema-utils/entity-field-key (:entity-str config) "location-id")
                   tracked? (some? (schema-utils/schema-field (:entity-schema config) loc-key))]
             timer (timer-routes/fetch-active-timers ctx config)]
         (when tracked? (get timer loc-key)))))

(defn- shared-origin
  "The one location every running timer sits at, or nil when none are
    running, they span several locations, or any has none — the cases the
    prompt cannot name."
  [ctx user-id location-ids]
  (let [ids (distinct location-ids)]
    (when (and (= 1 (count ids)) (first ids))
      (queries/get-entity-for-user (:biff/db ctx) (first ids) user-id :location))))

(defn set-current-location!
  "Persist the user's current location. When a real location was chosen and
   timers are running, respond with the relocate confirmation; otherwise
   clear the prompt area."
  [ctx]
  (let [user-id     (-> ctx :session :uid)
        location-id (timer-routes/uuid-param ctx "location-id")
        location    (when location-id
                      (queries/get-entity-for-user (:biff/db ctx)
                                                   location-id
                                                   user-id
                                                   :location))]
    (mutations/update-user!
     ctx
     user-id
     {:user/current-location-id (or (:xt/id location) :db/dissoc)})
    (let [location-ids (active-timer-location-ids ctx)]
      {:status 200
       :headers {"Content-Type" "text/html"}
       :body (if (and location (seq location-ids))
               (ui/fragment (relocate-prompt location
                                             (count location-ids)
                                             (shared-origin ctx user-id location-ids)))
               "")})))

(defn relocate!
  "End every running timer and start continuations at the new location.
   One instant is computed for the whole batch and used as both the old
   segments' end and the new ones' beginning, so every timer is cut at the
   same moment and the segments meet exactly — no gap, no counted overlap.

   Write-only, like every other timer mutation: it 303s back to the
   workspace rather than rendering anything, so the follow-up GET re-renders
   the whole page from a fresh db snapshot. That keeps every region
   consistent at once — active timers, recent logs, and the start list's
   recency ordering — with no partial-refresh wiring to keep in sync."
  [ctx]
  (when-let [location-id (timer-routes/uuid-param ctx "location-id")]
    (let [at (t/now)]
      (doseq [{:keys [config]} @timer-entity-configs
              timer (timer-routes/fetch-active-timers ctx config)]
        (timer-routes/relocate-timer! ctx config timer location-id at))))
  {:status 303
   :headers {"location" "/app/timers"}})

(def routes
  ["/timers" {}
   ["" {:get timer-workspace}]
   ["/active" {:get active-timers-fragment}]
   ["/start/:entity-str" {:post start-timer!}]
   ["/current-location" {:post set-current-location!}]
   ["/relocate" {:post relocate!}]])
