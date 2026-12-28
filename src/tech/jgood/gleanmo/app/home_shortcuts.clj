(ns tech.jgood.gleanmo.app.home-shortcuts
  "The signed-in Home at /app: what is running, shortcuts to the logs used
   most, pinned goals, and a few pages.

   The activity timeline used to be Home. Its queries are the slowest on the
   page, so it moved to /app/timeline. Home now loads with
   indexed lookups and links only. Pinned goals are deferred in their own tier
   so goal computation never holds up the shortcuts."
  (:require
   [tech.jgood.gleanmo.app.deferred :as deferred]
   [tech.jgood.gleanmo.app.goals :as goals]
   [tech.jgood.gleanmo.app.layout :as layout]
   [tech.jgood.gleanmo.app.overview :as overview]
   [tech.jgood.gleanmo.app.shared :as shared]
   [tech.jgood.gleanmo.db.queries :as db]
   [tech.jgood.gleanmo.db.relation-labels :as rel]
   [tech.jgood.gleanmo.ui :as ui]
   [tech.jgood.gleanmo.ui.icons :as icons]))

(def ^:private page-shortcuts
  "Pages without a phone tab that are worth one tap from Home."
  [{:label "goals" :href "/app/goals" :icon-node (icons/entity-icon :goal {:class "w-5 h-5 text-sd-a2t"})}
   {:label "calendar (year)" :href "/app/calendar/year" :icon-node (icons/calendar-days {:class "w-5 h-5 text-sd-a2t"})}
   {:label "stats & charts" :href "/app/dashboards/stats" :icon-node (icons/chart-column {:class "w-5 h-5 text-sd-a2t"})}])

(defn- shortcut-grid
  [items]
  [:div.grid.grid-cols-1.sm:grid-cols-2.lg:grid-cols-3.gap-x-4.gap-y-1
   (map shared/shortcut-link items)])

(defn- running-now
  "The Running now strip in a wrapper that stays on the page even when
   nothing runs, so its poll can pick up a timer started or stopped on
   another device (see `shared/live-refresh-trigger`). Hidden while empty so
   the column's spacing is the same as when the strip was absent."
  [ctx]
  (let [ctx    (assoc ctx ::rel/rel-cache (atom {}))
        timers (overview/active-timer-summaries ctx)]
    [:div {:id         "home-running-now"
           :hidden     (empty? timers)
           :hx-get     "/app/running-now"
           :hx-trigger shared/live-refresh-trigger
           :hx-swap    "outerHTML"}
     (overview/render-active-timers ctx timers)]))

(defn running-now-fragment
  "GET /app/running-now — Home's Running now strip, re-rendered for its poll."
  [ctx]
  {:status  200
   :headers {"Content-Type" "text/html"}
   :body    (ui/fragment (running-now ctx))})

(defn- pinned-goals-skeleton
  [ctx]
  [:div (deferred/skeleton-attrs "home-pinned-goals")
   (goals/pinned-goals-skeleton ctx)])

(defn- pinned-goals-region
  "In a full render: pinned goal cards when it computes the goals tier, their
   label-only skeleton otherwise."
  [ctx]
  (if (deferred/wants? ctx :goals)
    [:div {:id "home-pinned-goals"}
     (goals/pinned-goal-cards (goals/pinned-goal-entries ctx))]
    (pinned-goals-skeleton ctx)))

(defn- home-body
  [ctx goals-region]
  (let [show-bm-logs        (:show-bm-logs (db/resolve-user-settings ctx))
        logs                (remove :lead? (shared/visible-quick-actions show-bm-logs))
        {frequent true
         occasional false}  (group-by (comp boolean :frequent?) logs)]
    [:div.flex.flex-col.space-y-5
     ;; Visually hidden, as before: a visible title would spend the top of the
     ;; most-used page saying nothing. The page-heading invariant needs one.
     [:h1.sr-only "Home"]
     (running-now ctx)
     [:section.space-y-1 {:aria-label "Log most used"}
      (layout/section-header "Log")
      (shortcut-grid frequent)]
     goals-region
     [:section.space-y-1 {:aria-label "Log less often"}
      (layout/section-header "Less often")
      (shortcut-grid occasional)]
     [:section.space-y-1 {:aria-label "Pages"}
      (layout/section-header
       "Pages"
       [:a.text-sd-sub.no-underline.hover:underline {:href "/app/more"} "Everything"])
      (shortcut-grid page-shortcuts)]]))

(defn home-shell
  "Home with everything but pinned goals, plus the goals loader."
  [ctx]
  [:<>
   (home-body ctx (pinned-goals-skeleton ctx))
   (deferred/loader ctx {:tier :goals :region-ids ["home-pinned-goals"]})])

(defn home-full
  "Home with every region computed, or only the tier a loader asked for."
  [ctx]
  (home-body ctx (pinned-goals-region ctx)))
