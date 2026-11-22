(ns tech.jgood.gleanmo.app.layout
  "Shared page vocabulary: the small set of layout components every
   authenticated page is built from.

   These exist because pages were written at different times and drifted —
   nine different `h1` treatments, ten different container widths, ad-hoc
   empty states. A documented class list would not have stopped the next page
   from drifting again, so the vocabulary is components: use `page-shell` and
   you get the right width, padding, and bottom clearance for the mobile tab
   bar without deciding anything.

   See roadmap/065-navigation-redesign.md."
  (:require
   [tech.jgood.gleanmo.app.shared :as shared]))

(def content-widths
  "Content column widths, chosen by what the page *is* rather than by taste.

   :narrow — single-column flows: CRUD forms, the workout and boulder
             screens, anything you operate one-handed on a phone. Forms use
             this rather than a narrower tier of their own — a 24rem column
             centered in a ~64rem content area reads as adrift, and forms are
             the same shape as the custom screens already sitting here.
   :normal — standard reading/content pages.
   :wide   — dashboards and card grids that earn the horizontal room.
   :full   — pages doing their own layout (calendar year grid)."
  {:narrow "max-w-2xl"
   :normal "max-w-4xl"
   :wide   "max-w-6xl"
   :full   "w-full"})

(defn page-shell
  "An authenticated page: the Spacedash frame around a width-constrained
   column. The frame (`shared/side-bar`) owns the content padding and the
   phone nav, so pages only pick a width."
  [ctx {:keys [width]} & content]
  (shared/side-bar
   ctx
   (into [:div {:class (str (get content-widths (or width :normal)
                                 (:normal content-widths))
                            " w-full space-y-6")}]
         content)))

(defn page-header
  "Page title, optional subtitle, optional right-aligned actions.

   One `h1` treatment for the whole app (Saira, 34px; 28px on a phone);
   pages that want emphasis get it from the subtitle or actions, not from a
   bigger heading."
  [{:keys [title subtitle actions]}]
  [:div.flex.flex-wrap.items-center.justify-between.gap-3
   [:div.min-w-0
    [:h1.sd-title title]
    (when subtitle
      [:p.text-sm.text-sd-sub.mt-1.mb-0 subtitle])]
   (when actions
     [:div.flex.flex-wrap.items-center.gap-2.shrink-0 actions])])

(defn section-header
  "The label that separates sections within a page: Saira uppercase in the
   accent text color, no rule (system.md, Information). `right` is an
   optional trailing element (a count, a link)."
  ([label] (section-header label nil))
  ([label right]
   [:div.sd-section
    [:h2 label]
    (when right [:div.sd-section-meta right])]))

(defn card
  "A content panel. Borders only, no shadow (system.md, Depth). Accepts an
   optional leading attribute map."
  [& content]
  (let [[attrs content] (if (map? (first content))
                          [(first content) (rest content)]
                          [{} content])]
    (into [:div (update attrs :class
                        #(str "rounded-xl border-2 border-sd-row "
                              "p-4 sm:p-5" (when % (str " " %))))]
          content)))

(defn empty-state
  "What a surface shows when it has nothing yet.

   Always offers a way forward: before this vocabulary existed, several empty
   states were bare text that left the user stuck (see the timer dashboard
   note in roadmap/048-inline-entity-creation.md)."
  [{:keys [message action]}]
  [:div {:class (str "rounded-xl border-2 border-dashed border-sd-row "
                     "p-6 text-center space-y-3")}
   [:p.text-sm.text-sd-sub message]
   (when action [:div action])])
