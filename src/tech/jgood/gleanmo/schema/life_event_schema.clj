(ns tech.jgood.gleanmo.schema.life-event-schema
  "Broad life events for the memento mori calendar (`/app/calendar/life`).

   Experimental draft: see roadmap/113-memento-mori-calendar.md for the
   field-by-field rationale and the open questions."
  (:require
   [tech.jgood.gleanmo.schema.meta :as sm]))

(def category-enum
  "Broad kinds of life event. The calendar colors a period by its category.
   Kept short on purpose: four accents are available (system.md), so a fifth
   distinct category would have to repeat a color."
  [:enum :place :education :work :relationship :other])

(def color-enum
  "Named colors that can override a life event's default color. Each has a
   light and a dark shade (`--sd-ev-*` in resources/tailwind.css)."
  [:enum :red :orange :yellow :green :cyan :blue :violet :pink])

;; A life event is either a milestone or a period, and the stored attributes
;; say which. There is no `kind` enum: the positive fact is the field that is
;; present (the same argument as roadmap/112's soft-edge ranges).
;;
;; - Milestone (a point: "married", "moved"): `life-event/day` only.
;; - Period (an interval: "lived in Chicago", "job at X"):
;;   `life-event/beginning`, plus `life-event/end` once it is over. A period
;;   with no end is ongoing and is drawn up to today.
;;
;; Dates are `:local-date`, not `:instant`. Life events are remembered at day
;; precision or coarser, and an instant would invent a time of day and a time
;; zone nobody recorded (precedent: `nutrition-day/day`, `goal/starts-on`).
;; `schema/rules.clj` enforces: exactly one of `day` or `beginning`; `end`
;; only with `beginning`; `end` not before `beginning`.
(def life-event
  [:map {:closed true}
   [:xt/id :life-event/id]
   [::sm/type [:enum :life-event]]
   [::sm/deleted-at {:optional true} :instant]
   [::sm/created-at :instant]
   [:user/id :user/id]
   [:life-event/label {:crud/priority 1} :string]
   [:life-event/category {:crud/priority 2, :crud/label "Category"}
    category-enum]
   [:life-event/day
    {:optional    true,
     :crud/priority 3,
     :crud/label  "Day (milestone)",
     :crud/description "For a single moment. Leave empty for a period."}
    :local-date]
   [:life-event/beginning
    {:optional    true,
     :crud/priority 4,
     :crud/label  "Beginning (period)",
     :crud/description "For a stretch of life. Leave empty for a milestone."}
    :local-date]
   [:life-event/end
    {:optional    true,
     :crud/priority 5,
     :crud/label  "End (period)",
     :crud/description "Leave empty while the period is ongoing."}
    :local-date]
   ;; Clearable, so an edit can go back to the default color.
   [:life-event/color
    {:optional       true,
     :crud/clearable true,
     :crud/priority  6,
     :crud/label     "Color override",
     :crud/description "Leave empty for the default color."}
    color-enum]
   [:life-event/notes {:optional true, :crud/priority 7} :string]
   [:life-event/sensitive {:optional true} :boolean]])
