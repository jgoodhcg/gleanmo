(ns tech.jgood.gleanmo.app.shared
  (:require
   [clojure.string :as str]
   [com.biffweb    :as biff]
   [tech.jgood.gleanmo.db.queries :as query]
   [tech.jgood.gleanmo.goals.dashboard :as goals]
   [tech.jgood.gleanmo.ui.icons :as icons]
   [tick.core      :as t])
  (:import
   [java.time ZoneId]
   [java.time LocalDateTime]
   [java.time ZonedDateTime]))

(defn gleanmo-wordmark
  "Render the Gleanmo wordmark used in navigation chrome."
  []
  [:div.gleanmo-wordmark
   [:span.gleanmo-wordmark-bracket "[["]
   [:span.gleanmo-wordmark-core "GLEANMO"]
   [:span.gleanmo-wordmark-bracket "]]"]])

(defn nav-bar
  [{:keys [user-id account-url]}]
  (let [account-link (or account-url
                         (when user-id (str "/app/users/" user-id))
                         "/app/my-user")]
    [:div.flex.items-center.space-x-6
     (gleanmo-wordmark)
     [:a.link {:href account-link} "account"]
     [:a.link {:href "/app"} "home"]
     [:a.link {:href "/app/habits"} "habits"]
     [:a.link {:href "/app/habit-logs"} "habit-logs"]
     [:a.link {:href "/app/locations"} "locations"]
     [:a.link {:href "/app/meditations"} "meditations"]
     [:a.link {:href "/app/visualizations"} "visualizations"]
     [:a.link {:href "/app/meditation-logs"} "meditation-logs"]
     [:a.link {:href "/app/ical-urls"} "ical-urls"]
     [:a.link {:href "/app/stats/habit-patterns"} "habit-logs data viz"]
     (biff/form
      {:action "/auth/signout",
       :class  "inline"}
      [:button.link {:type "submit"}
       "Sign out"])]))

(defn- visibility-off-button
  "A secondary pill that turns one visibility setting back off. Shown in the
   menu while the setting is on, so the user can see it is on."
  [user-id action icon label]
  (biff/form
   {:action (str "/app/users/" user-id "/settings/" action),
    :method "post",
    :class  "m-0"}
   [:button {:type  "submit"
             :class "sd-btn sd-btn-sm w-full justify-start"
             :title (str "Hide " label)}
    icon
    [:span label]]))

(defn turn-off-sensitive-button
  "Show a button to turn off sensitive display when sensitive mode is enabled.
   Takes a boolean show-sensitive parameter and user-id for the form action."
  [show-sensitive user-id]
  (when show-sensitive
    (visibility-off-button user-id "turn-off-sensitive" (icons/lock) "Sensitive")))

(defn turn-off-archived-button
  "Show a button to turn off archived display when archived mode is enabled.
   Takes a boolean show-archived parameter and user-id for the form action."
  [show-archived user-id]
  (when show-archived
    (visibility-off-button user-id "turn-off-archived" (icons/archive) "Archived")))

(defn turn-off-bm-logs-button
  "Show a button to hide BM logs in overview, sidebar, and dashboards when visible."
  [show-bm-logs user-id]
  (when show-bm-logs
    (visibility-off-button user-id "turn-off-bm-logs" (icons/entity-icon :bm-log) "BM logs")))

(def quick-action-items
  "Logging destinations ordered by measured use (28-day Plausible sample — see
   roadmap/063-qol-quick-actions.md item 1). Shared by the sidebar and the
   /app/log hub so the two can never drift apart.

   `:lead?` marks the timer workspace, which the sidebar renders among the
   primary surfaces rather than in this list; `:bm?` marks the entry gated
   behind the show-bm-logs setting. `:entity` names the entity whose registry
   icon the entry wears; the timer workspace has none (see
   `quick-action-icon`)."
  [{:label "timers", :href "/app/timers", :lead? true}
   {:label "habit log", :href "/app/crud/form/habit-log/new", :entity :habit-log}
   {:label "project log",
    :href  "/app/crud/form/project-log/new",
    :entity :project-log}
   {:label "medication log",
    :href  "/app/crud/form/medication-log/new",
    :entity :medication-log}
   {:label "bm log",
    :href  "/app/crud/form/bm-log/new",
    :entity :bm-log,
    :bm?   true}
   {:label "workout", :href "/app/exercise/session", :entity :exercise-session}
   {:label "bouldering", :href "/app/boulder/session", :entity :boulder-session}
   {:label "symptom log",
    :href  "/app/crud/form/symptom-log/new",
    :entity :symptom-log}
   {:label "mood log", :href "/app/crud/form/mood-log/new", :entity :mood-log}
   {:label "meditation log",
    :href  "/app/crud/form/meditation-log/new",
    :entity :meditation-log}
   {:label "reading log",
    :href  "/app/crud/form/reading-log/new",
    :entity :reading-log}
   {:label "calendar event",
    :href  "/app/crud/form/calendar-event/new",
    :entity :calendar-event}
   {:label "task (full form)", :href "/app/crud/form/task/new", :entity :task}])

(defn quick-action-icon
  "The icon for a `quick-action-items` entry: its entity's registry icon, or
   the timer glyph for the entity-less timer workspace."
  [{:keys [entity]} opts]
  (if entity
    (icons/entity-icon entity opts)
    (icons/timer opts)))

(defn visible-quick-actions
  "Quick action items with the bm-log entry dropped unless the user has bm
   logs turned on."
  [show-bm-logs]
  (remove #(and (:bm? %) (not show-bm-logs)) quick-action-items))

(def primary-surfaces
  "Layer 1 of the navigation: the handful of places the app is actually used
   from, grouped by intent rather than by implementation. Everything else is
   reachable *through* these rather than sitting beside them in a flat list.
   Shared by the desktop sidebar and the mobile tab bar so the two agree."
  [{:label "home",   :icon icons/house, :href "/app"}
   {:label "timers", :icon icons/timer, :href "/app/timers"}
   {:label "log",    :icon icons/plus,  :href "/app/log"}
   {:label "today",  :icon icons/check, :href "/app/task/today"}])

(defn- surface-active?
  "Whether `href` is the surface the current request is on. Home is matched
   exactly; everything else by prefix so drill-down pages keep their tab lit."
  [uri href]
  (if (= href "/app")
    (= uri "/app")
    (and uri (str/starts-with? uri href))))

(def ^:private toggle-menu-js
  "Swaps the menu in for the page content on a phone. The menu carries its own
   close, so opening it is never a trap."
  "document.getElementById('sidebar').classList.toggle('hidden');
   document.getElementById('sidebar').classList.toggle('flex');
   document.getElementById('side-bar-page-content').classList.toggle('hidden');")

(defn mobile-tab-bar
  "Phone navigation: the Spacedash elbow nav, sticky at the viewport bottom
   (.interface-design/system.md, Layout: the frame). The left frame bar drops
   into the elbow and the primary surfaces grow out of it as a button bar.
   The last control swaps in the menu, which holds the full layered
   navigation and its own close."
  [ctx]
  (let [uri (:uri ctx)]
    [:nav.sd-bnav {:aria-label "Primary"}
     [:div.sd-elbow {:aria-hidden "true"}]
     (for [{:keys [label icon href]} primary-surfaces
           :let [active? (surface-active? uri href)]]
       [:a (cond-> {:key href :href href}
             active? (assoc :aria-current "page"))
        (icon)
        [:span label]])
     [:button {:type          "button"
               :aria-label    "Open navigation menu"
               :aria-controls "sidebar"
               :onclick       toggle-menu-js}
      (icons/menu)
      [:span "more"]]]))

(defn- sidebar-link
  "A menu link: icon beside its label; the current page is marked."
  [uri href icon label]
  [:a (cond-> {:class "sd-menu-link" :href href}
        (= uri href) (assoc :aria-current "page"))
   icon [:span label]])

(defn- pinned-goal-links
  "Pinned, unarchived goals as links nested under \"goals\"
   (roadmap/091-pinned-goals.md, 2026-10-06). One sparse-flag lookup and no
   progress computed; goals the visibility settings hide stay out."
  [{:keys [biff/db uri]} user-id settings]
  (let [pinned (remove #(true? (:goal/archived %))
                       (query/pinned-goals-for-user db user-id))]
    (for [g (goals/visible-goals db user-id pinned settings)
          :let [href (str "/app/goal/" (:xt/id g))]]
      [:a (cond-> {:key               href
                   :href              href
                   :data-sidebar-goal (str (:xt/id g))
                   :class             "sd-menu-link sd-menu-sub truncate"}
            (= uri href) (assoc :aria-current "page"))
       (:goal/label g)])))

(def ^:private clock-js
  "Fills the frame clock from the browser's clock and keeps it current.
   Runs inline right after the clock so the frame never paints empty."
  "(function () {
     var el = document.currentScript.previousElementSibling;
     var D = ['SUN','MON','TUE','WED','THU','FRI','SAT'];
     var M = ['JAN','FEB','MAR','APR','MAY','JUN','JUL','AUG','SEP','OCT','NOV','DEC'];
     function p(n) { return String(n).padStart(2, '0'); }
     function tick() {
       var d = new Date();
       el.querySelector('.sd-date').textContent = D[d.getDay()] + ' ' + d.getDate() + ' ' + M[d.getMonth()] + ' ·\u00a0';
       el.querySelector('.sd-time').textContent = p(d.getHours()) + ':' + p(d.getMinutes());
     }
     tick();
     setInterval(tick, 15000);
   })();")

(defn- frame-top
  "The top frame bar: brand tab, long a1 segment, short a2, the a4 clock, and
   the a3 end cap."
  [home-url]
  [:div.sd-ftop
   [:a.sd-fseg.sd-brand {:href home-url :style {:background "var(--sd-a1)"}} "Gleanmo"]
   [:div.sd-fseg {:aria-hidden "true" :style {:background "var(--sd-a1)" :flex "1 1 auto"}}]
   [:div.sd-fseg {:aria-hidden "true" :style {:background "var(--sd-a2)" :flex "0 0 64px"}}]
   [:div.sd-fseg.sd-clock {:style {:background "var(--sd-a4)"}}
    [:span.sd-date] [:span.sd-time]]
   [:script {:dangerouslySetInnerHTML {:__html clock-js}}]
   [:div.sd-fseg {:aria-hidden "true" :style {:background "var(--sd-a3)" :flex "0 0 44px"}}]])

(defn- frame-left
  "The left frame bar: a1 (grows), a4, a2 (grows, rounded bottom)."
  []
  [:div.sd-fleft {:aria-hidden "true"}
   [:div.sd-fseg {:style {:background "var(--sd-a1)" :flex "1 1 auto" :max-height "40vh"}}]
   [:div.sd-fseg {:style {:background "var(--sd-a4)" :flex "0 0 56px"}}]
   [:div.sd-fseg {:style {:background "var(--sd-a2)" :flex "1 1 auto"}}]])

(defn public-frame
  "Render the Spacedash frame for a page without an authenticated menu."
  [& content]
  [:div.sd-frame
   (frame-top "/")
   (frame-left)
   [:div.sd-fmain
    [:div.sd-fillet {:aria-hidden "true"}]
    (into [:div.sd-content] content)]])

(defn side-bar
  "The authenticated app shell: the Spacedash frame around the menu column
   and the page content. The name is historical — it used to be a sidebar.
   On a phone the menu replaces the content when opened from the elbow nav."
  [{:keys [session uri] :as ctx} & content]
  (let [user-id     (:uid session)
        {:keys [show-sensitive show-archived show-bm-logs] :as settings}
        (query/resolve-user-settings ctx)
        account-url (str "/app/users/" user-id)
        {:keys [super-user]} (query/get-user-authz (:biff/db ctx) user-id)
        super-user? (true? super-user)]
    [:div.sd-frame
     ;; Skip link for keyboard users (visually hidden until focused)
     [:a.link
      {:href "#side-bar-page-content"
       :class
       "sr-only focus:not-sr-only focus:absolute focus:top-2 focus:left-2 focus:z-50 focus:bg-sd-bg focus:px-4 focus:py-2 focus:rounded"}
      "Skip to content"]
     (frame-top "/app")
     (frame-left)
     [:div.sd-fmain
      [:div.sd-fillet {:aria-hidden "true"}]
      ;; Menu column: always beside the content on desktop; on a phone it
      ;; replaces the content when opened from "more".
      [:nav#sidebar.sd-menu.hidden.md:flex.flex-col.z-30
       {:aria-label "Menu"}
       [:div.sd-menu-close.flex.items-center.justify-between.gap-3.mb-2
        [:span.sd-label.text-sd-sub "Menu"]
        [:button.sd-btn.sd-btn-icon
         {:type          "button"
          :aria-label    "Close navigation menu"
          :title         "Close menu"
          :aria-controls "sidebar"
          :onclick       toggle-menu-js}
         (icons/x)]]
       ;; Visibility settings that are on, each with a way to turn it off.
       [:div.flex.flex-col.gap-1
        (turn-off-sensitive-button show-sensitive user-id)
        (turn-off-archived-button show-archived user-id)
        (turn-off-bm-logs-button show-bm-logs user-id)]

       ;; Layer 1 — primary surfaces, same set as the phone nav: a button bar.
       [:div.sd-bar.sd-bar-v.mt-2
        (for [{:keys [label icon href]} primary-surfaces]
          [:a (cond-> {:key href :href href}
                (surface-active? uri href) (assoc :aria-current "page"))
           (icon)
           [:span label]])]

       ;; Layer 2 — log something. Ordered by measured use (28-day Plausible
       ;; sample, see roadmap/063-qol-quick-actions.md item 1); the order lives in
       ;; `quick-action-items`, shared with the home strip and the /app/log hub.
       [:div.sd-menu-label "Log something"]
       (for [{:keys [label href] :as item} (remove :lead? (visible-quick-actions
                                                           show-bm-logs))]
         [:a (cond-> {:key href :href href :class "sd-menu-link"}
               (= uri href) (assoc :aria-current "page"))
          (quick-action-icon item nil)
          [:span label]])

       ;; Layer 3 — look back at what was logged.
       [:div.sd-menu-label "Review"]
       (sidebar-link uri "/app/goals" (icons/entity-icon :goal) "goals")
       (pinned-goal-links ctx user-id settings)
       (sidebar-link uri "/app/calendar/year" (icons/calendar-days) "calendar (year)")
       (sidebar-link uri "/app/dashboards/stats" (icons/chart-column) "stats & charts")
       (sidebar-link uri "/app/stats/medication-history"
                     (icons/entity-icon :medication-log)
                     "medication history")
       (sidebar-link uri "/app/dashboards/activity-logs" (icons/list-checks) "activity logs")

       ;; Layer 4 — manage the data and the account behind it all.
       [:div.sd-menu-label "Manage"]
       (sidebar-link uri "/app/dashboards/entities" (icons/boxes) "manage entities")
       (sidebar-link uri "/app/task/focus" (icons/target) "task focus")
       (sidebar-link uri account-url (icons/settings) "account")
       (when super-user?
         (sidebar-link uri "/app/monitoring/performance" (icons/shield) "monitoring"))

       (biff/form
        {:action "/auth/signout",
         :class  "mt-6"}
        [:button.sd-btn.sd-btn-sm {:type "submit"}
         "sign out"])]

      ;; Page content. The phone nav is sticky and in flow, so nothing needs
      ;; bottom clearance for it.
      [:main.sd-content
       {:id       "side-bar-page-content"
        :tabindex "-1"}
       content]]
     (mobile-tab-bar ctx)]))

(def local-date-time-fmt "yyyy-MM-dd'T'HH:mm")

(def zoned-date-time-fmt "yyyy-MM-dd HH:mm z")

(defn format-date-time-local
  [instant zone-id]
  (->> (t/in instant zone-id)
       (t/format (t/formatter local-date-time-fmt))))

(defn get-user-time-zone
  "Takes biff context (db, session) and queries for user time zone. If it doesn't exist returns UTC. All returns are Strings."
  [{:keys [biff/db session]}]
  (let [user-id (:uid session)]
    (or (-> (query/get-entity-by-id db user-id)
            :user/time-zone)
        "UTC")))

(defn user-zone-id
  "Return the current user's ZoneId from settings, defaulting safely to UTC."
  [ctx]
  (try
    (ZoneId/of (get-user-time-zone ctx))
    (catch Exception _
      (ZoneId/of "UTC"))))

(defn user-local-date
  "Return the current local date in the current user's timezone."
  [ctx]
  (java.time.LocalDate/now (user-zone-id ctx)))

(defn ensure-vector
  [item]
  (if (vector? item)
    item
    [item]))

(defn param-true?
  "For form checkboxes and query params"
  [v]
  (or (= v "on") (= v "true")))

(defn local-path
  "Return `target` when it is a path on this site, else `fallback`. Used for
   user-supplied `redirect` values so they can't send the browser off-site
   (`//host`, `/\\host`, `https:`) or run script (`javascript:`). Control
   characters and spaces are refused too: browsers strip some of them, which
   can turn an innocent-looking path into `//host`."
  [target fallback]
  (if (and (string? target)
           (re-matches #"/(?![/\\])[^\\\x00-\x20\x7f]*" target))
    target
    fallback))

(defn search-str-xform
  [s]
  (some-> s
          str/lower-case
          str/trim))

(defn link-button
  [{:keys [href label]}]
  [:a.form-button-primary.font-bold.py-2.px-4.rounded.w-full.md:w-96.mt-6
   {:href href} label])

(defn time-zone-select
  [time-zone]
  [:div
   [:label.form-label {:for "time-zone"}
    "Time Zone"]
   [:div.mt-2
    [:select.form-select
     {:name "time-zone", :required true, :autocomplete "off"}
     (->> (ZoneId/getAvailableZoneIds)
          sort
          (map (fn [zoneId]
                 [:option
                  {:value    zoneId,
                   :selected (= zoneId time-zone)} zoneId])))]]])

(defn str->instant
  "Return nil if string is empty or invalid format"
  [date-time-str zone-id]
  (when (not (str/blank? date-time-str))
    (some-> date-time-str
            (LocalDateTime/parse)
            (ZonedDateTime/of zone-id)
            (t/instant))))

(defn str->instant!
  "Convert string to instant, throwing exception if conversion fails.
   Throws IllegalArgumentException if input is blank or parsing fails."
  [date-time-str zone-id]
  (if (str/blank? date-time-str)
    (throw (IllegalArgumentException. "Date time string cannot be blank"))
    (try
      (-> date-time-str
          (LocalDateTime/parse)
          (ZonedDateTime/of zone-id)
          (t/instant))
      (catch Exception e
        (throw (IllegalArgumentException.
                (str "Failed to parse date time string: " date-time-str
                     " with zone ID: " zone-id
                     ". Error: "       (.getMessage e))
                e))))))

;; Live timers tick client-side: any element carrying data-epoch-ms gets its
;; text recomputed every second from the wall clock, so a page showing a
;; running interval needs no reloads. Default fmt is a stopwatch 'm:ss';
;; data-fmt "session" renders '45s' / '12 min' / '1h 5m'.
;;
;; Shared because three screens render running timers — the workout session,
;; the bouldering session, and the home overview's "Running now" strip — and
;; they should agree on the format.
(def tick-script
  "document.querySelectorAll('[data-epoch-ms]').forEach(function (el) {
     function render() {
       var s = Math.max(0, Math.floor((Date.now() - Number(el.dataset.epochMs)) / 1000));
       var m = Math.floor(s / 60);
       el.textContent = el.dataset.fmt === 'session'
         ? (s < 60 ? s + 's' : m < 60 ? m + ' min' : Math.floor(m / 60) + 'h ' + (m % 60) + 'm')
         : m + ':' + String(s % 60).padStart(2, '0');
     }
     render();
     setInterval(render, 1000);
   });")

(defn epoch-ms
  "An instant as a millisecond epoch string, for a data-epoch-ms attribute."
  [instant]
  (when instant
    (str (t/millis (t/between (t/epoch) instant)))))
