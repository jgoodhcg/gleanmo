(ns tech.jgood.gleanmo.life-calendar.weeks
  "Pure week math for the memento mori calendar (roadmap/113).

   The grid has one row per year of age and `weeks-per-row` cells per row,
   the classic \"life in weeks\" layout. A row starts on a birthday. A date's
   cell is its age in whole years (the row) and the whole weeks since the
   last birthday (the column). A year is 52 weeks and one or two days, so the
   last day or two of each year of age folds into week 52 rather than
   spilling into a 53rd column. Rows therefore always line up with
   birthdays, at the cost of the final cell of each row being 8 or 9 days.

   Every function here takes `java.time.LocalDate` values and no database or
   request, so the grid is fully testable."
  (:import
   [java.time LocalDate Period]
   [java.time.temporal ChronoUnit]))

(def weeks-per-row
  "Columns in the grid: weeks in one year of age."
  52)

(def default-rows
  "Years of age the grid shows when nothing reaches further."
  100)

(defn week-cell
  "`{:year y, :week w}` (both zero-based) for `date` in a life that began on
   `birth`, or nil when `date` is before `birth`."
  [^LocalDate birth ^LocalDate date]
  (when-not (.isBefore date birth)
    (let [year        (.getYears (Period/between birth date))
          anniversary (.plusYears birth year)
          days        (.between ChronoUnit/DAYS anniversary date)]
      {:year year
       :week (min (dec weeks-per-row) (quot days 7))})))

(defn cell-index
  "Position of a `{:year :week}` cell in row-major order."
  [{:keys [year week]}]
  (+ (* year weeks-per-row) week))

(defn date->index
  "Cell index of `date`, or nil before `birth`."
  [birth date]
  (some-> (week-cell birth date) cell-index))

(defn index->cell
  "Inverse of `cell-index`."
  [index]
  {:year (quot index weeks-per-row)
   :week (rem index weeks-per-row)})

(defn cell-start
  "First date of the cell at `index`."
  ^LocalDate [^LocalDate birth index]
  (let [{:keys [year week]} (index->cell index)]
    (.plusDays (.plusYears birth year) (* 7 week))))

(defn weeks-lived
  "Cells fully behind `today`: the index of today's cell, which is the count
   of cells before it. Zero before birth."
  [birth today]
  (or (date->index birth today) 0))

(defn event-span
  "`[first last]` cell indexes (inclusive) a life event covers, or nil when it
   cannot be drawn.

   - Milestone (`:life-event/day`): one cell. Nil before birth.
   - Period (`:life-event/beginning`, optional `:life-event/end`): from the
     beginning to the end, or to today while ongoing. A part before birth is
     clipped; a period that ended before birth is nil. An ongoing period that
     starts in the future covers its first cell only."
  [birth today event]
  (let [{:life-event/keys [day beginning end]} event]
    (cond
      day
      (when-let [i (date->index birth day)]
        [i i])

      beginning
      (let [^LocalDate stop (or end
                                (if (.isAfter ^LocalDate beginning today)
                                  beginning
                                  today))]
        (when-not (.isBefore stop ^LocalDate birth)
          (let [start (if (.isBefore ^LocalDate beginning birth) birth beginning)]
            [(date->index birth start) (date->index birth stop)])))

      :else nil)))

(defn row-count
  "Rows to draw: `default-rows`, or more when today or an event reaches past
   them."
  [birth today events]
  (let [last-indexes (cons (weeks-lived birth today)
                           (keep (comp second #(event-span birth today %))
                                 events))]
    (max default-rows
         (inc (quot (apply max last-indexes) weeks-per-row)))))

(defn- period?
  [event]
  (some? (:life-event/beginning event)))

(defn grid
  "Everything the page draws, as data.

   Returns `{:rows n, :lived k, :cells [...]}` where `:lived` is also the
   index of today's cell, and each cell is
   `{:index i, :status s, :period p, :milestones [...]}`:

   - `:status` is `:lived` before today's cell, `:current` on it, `:future`
     after it.
   - `:period` is the event that colors the cell. Periods overlap (a job
     inside a city), so the shortest covering period wins: the most specific
     description of that week. Ties keep the earlier-starting period.
   - `:milestones` are the milestones that fall in that week."
  [birth today events]
  (let [rows      (row-count birth today events)
        n         (* rows weeks-per-row)
        current   (weeks-lived birth today)
        spans     (keep (fn [e] (when-let [s (event-span birth today e)] [e s]))
                        events)
        ;; Paint longest first so shorter periods overwrite them.
        periods   (->> spans
                       (filter (comp period? first))
                       (sort-by (fn [[_ [a b]]] [(- (- b a)) (- a)])))
        painted   (reduce (fn [acc [e [a b]]]
                            (reduce #(assoc! %1 %2 e) acc
                                    (range a (inc (min b (dec n))))))
                          (transient (vec (repeat n nil)))
                          periods)
        painted   (persistent! painted)
        milestones (->> spans
                        (remove (comp period? first))
                        (group-by (comp first second))
                        (#(update-vals % (partial mapv first))))]
    {:rows    rows
     :lived   current
     :cells   (mapv (fn [i]
                      {:index      i
                       :status     (cond (< i current) :lived
                                         (= i current) :current
                                         :else         :future)
                       :period     (nth painted i)
                       :milestones (get milestones i [])})
                    (range n))}))
