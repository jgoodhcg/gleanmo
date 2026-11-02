(ns tech.jgood.gleanmo.app.workout
  "Custom workout flow: one screen to run an exercise session — start/stop
   timed sets and log lines — instead of bouncing between generic CRUD forms.
   Naming follows gym vocabulary (see the exercise schema ns): a session
   contains timed *sets*; each set contains one *line* per exercise performed,
   so a superset is one set with several lines.

   The screen has four states, all served from the one URL
   /app/exercise/session and all derived from the data rather than the path
   (see 'One URL' below):

     idle          no open session — start one, or open a recent summary
     recording     a set is running — live timer card with the log form below
     stopped       the newest set has ended with nothing logged on it — the
                   frozen timer takes the running card's place, log form
                   unchanged beneath it
     between-sets  none of the above — 'Start set' is the primary action, and
                   every set in the history can still be filled in

   Interaction design rationale: a set is an interval, and lines are logged
   *after* the work happens, so an honest interval needs one interaction
   before the work (Start set) and one after. Recording therefore offers two
   exits, and which one is cheaper depends on whether you already know what
   you did:

     'Log <exercise> × <reps>' logs and stops in one action. The ~80% case
     (one exercise per set, prefilled from memory) closes in a single tap and
     forgetting to stop is impossible on that path. 'Log + keep timing' is the
     superset variant — the exceptional case pays the extra decision.

     'Stop timer' stops the clock having recorded nothing. This is the honest
     move when reaching for the picker would cost real seconds of timer
     accuracy, and it is deliberately not a dead end: the screen enters the
     stopped state, where the log form stays exactly where it was — same
     card, same fields, same primary button — now writing into the set you
     just stopped instead of into a running one. Nothing about logging
     changes except that the clock is no longer moving. 'Resume timer' takes
     the clock back if you stopped a beat early; 'Skip' starts the next set
     and leaves the bare one in the history, where '+ Add exercise' can still
     describe it later.

   Every set card carries '+ Add exercise' and every line row opens an inline
   editor, so any set from any session stays fillable and correctable long
   after the fact — none of it touching the interval.

   One URL, no state in the path: which state you see follows from the open
   session and the open set, and both can change from another device or from
   'End session'. A /recording path would be a second source of truth that
   can disagree with the data, and a bookmark or back-button that lands on a
   state that no longer exists. Identity does belong in the path, and already
   is — /session/:id/summary names one session.

   Lines are always written against a set id, never against 'whatever is
   running'. That is what lets a set be timed now and described later, and it
   is why the fragment routes below (line/:id/edit, set/:id/line/new) exist:
   they fetch one exercise picker on demand instead of rendering hundreds of
   options per set into the history.

   If a line is logged with no set running we still accept it rather than lose
   data: a set is created on the spot and closed immediately, flagged
   auto-started, since its beginning is fabricated (the end — the log moment —
   is accurate). Ending a session force-closes any open set flagged
   auto-ended. See the exercise-set schema for how analysis treats the flags."
  (:require
   [cheshire.core :as cheshire]
   [clojure.string :as str]
   [com.biffweb :as biff]
   [tech.jgood.gleanmo.app.deferred :as deferred]
   [tech.jgood.gleanmo.app.layout :as layout]
   [tech.jgood.gleanmo.app.shared :as shared]
   [tech.jgood.gleanmo.crud.forms.inputs :as inputs]
   [tech.jgood.gleanmo.db.mutations :as mutations]
   [tech.jgood.gleanmo.db.queries :as queries]
   [tech.jgood.gleanmo.schema.meta :as sm]
   [tech.jgood.gleanmo.ui :as ui]
   [tick.core :as t]))

(def ^:private screen-url "/app/exercise/session")

(defn- redirect-param [] (java.net.URLEncoder/encode screen-url "UTF-8"))

(defn- open-session
  [{:keys [biff/db session] :as ctx}]
  (first (queries/active-timers-for-user
          db (:uid session) :exercise-session
          :exercise-session/beginning :exercise-session/end
          :user-settings (queries/resolve-user-settings ctx))))

(defn- session-sets
  [{:keys [biff/db session]} session-id]
  (queries/sets-for-session db (:uid session) session-id))

(defn- lines-by-set
  [{:keys [biff/db session]} set-ids]
  (group-by :exercise-line/set-id
            (queries/lines-for-sets db (:uid session) set-ids)))

(defn- exercises-for-user
  "The user's exercises (id and label only), sorted by label."
  [{:keys [biff/db session]}]
  (queries/exercise-labels-for-user db (:uid session)))

(defn- picker-options
  "The exercise list in the shape the shared picker takes, so it renders
   from the list the screen already read instead of reading its own.
   Labels fall back the way `relation-labels/entity->label` does."
  [exercises]
  (mapv (fn [{:keys [xt/id exercise/label]}]
          {:id    id
           :label (if (str/blank? label) (subs (str id) 0 8) label)})
        exercises))

(def ^:private memory-line-sample
  "How many recent lines the prefill memory reads. Enough to cover every
   exercise in a normal rotation several times over."
  200)

(def ^:private memory-window-days
  "How far back the memory scan looks before giving up and reading all
   history. Exercise-line is the densest type there is, so the window is what
   keeps this page's cost flat — see `queries/recent-lines-for-user`."
  120)

(defn- memory-from-lines
  "Exercise memory (see `exercise-memory`) from lines ordered newest first."
  [lines]
  {:by-exercise (reduce (fn [acc line]
                          (let [ex-id (:exercise-line/exercise-id line)]
                            (if (contains? acc ex-id)
                              acc
                              (assoc acc ex-id
                                     {:reps          (:exercise-line/reps line)
                                      :weight        (:exercise-line/weight line)
                                      :unit          (some-> (:exercise-line/weight-unit line) name)
                                      :distance      (:exercise-line/distance line)
                                      :distance-unit (some-> (:exercise-line/distance-unit line) name)
                                      :duration      (:exercise-line/duration-seconds line)}))))
                        {}
                        lines)
   :last        (:exercise-line/exercise-id (first lines))})

(defn- exercise-memory
  "The user's most recently logged reps/weight/distance per exercise, so the
   entry form can prefill what they did last time instead of a fixed default.
   Returns
   {:by-exercise {exercise-id {:reps _ :weight _ :unit _
                               :distance _ :distance-unit _}}
    :last exercise-id}           ; from the single most recent line overall

   Reads the newest `memory-line-sample` lines from the last
   `memory-window-days` — memory for an exercise not logged in that window
   falls back to defaults. Coming back after a long layoff reads all history
   once rather than showing a blank form."
  [{:keys [biff/db session]}]
  (let [uid   (:uid session)
        since (t/<< (t/now) (t/new-duration memory-window-days :days))]
    (memory-from-lines
     (or (not-empty (queries/recent-lines-for-user
                     db uid memory-line-sample :since since))
         (queries/recent-lines-for-user db uid memory-line-sample)))))

(defn- parse-int* [s] (when-not (str/blank? s) (parse-long s)))
(defn- parse-num* [s] (when-not (str/blank? s) (parse-double s)))

(defn- line-summary
  "One-string form used for the running set's chips: 'pullup × 12 @ 45 lbs'."
  [line exercises-by-id]
  (let [ex-label (get-in exercises-by-id [(:exercise-line/exercise-id line) :exercise/label] "Unknown")
        reps     (:exercise-line/reps line)
        weight   (:exercise-line/weight line)
        unit     (some-> (:exercise-line/weight-unit line) name)
        distance (:exercise-line/distance line)
        d-unit   (some-> (:exercise-line/distance-unit line) name)]
    (str ex-label
         (when reps (str " × " reps))
         (when weight (str " @ " weight (when unit (str " " unit))))
         (when distance (str " — " distance (when d-unit (str " " d-unit)))))))

(defn- line-detail
  "Right-aligned detail for history rows: '12 × 45 lbs', or '12 reps' for
   bodyweight, falling back to distance for cardio-style lines."
  [line]
  (let [reps     (:exercise-line/reps line)
        weight   (:exercise-line/weight line)
        unit     (some-> (:exercise-line/weight-unit line) name)
        distance (:exercise-line/distance line)
        d-unit   (some-> (:exercise-line/distance-unit line) name)]
    (cond
      (and reps weight) (str reps " × " weight " " (or unit "lbs"))
      reps              (str reps " reps")
      distance          (str distance (when d-unit (str " " d-unit)))
      (:exercise-line/duration-seconds line)
      (str (:exercise-line/duration-seconds line) " s")
      :else             "—")))

(defn- fmt-clock
  "m:ss, like a stopwatch — used for set durations."
  [beginning end]
  (let [secs (t/seconds (t/between beginning end))]
    (format "%d:%02d" (quot secs 60) (mod secs 60))))

(defn- fmt-session-len
  "'12 min' under an hour, '1h 5m' over — used for session durations."
  [beginning end]
  (let [m (quot (t/seconds (t/between beginning end)) 60)]
    (if (< m 60) (str m " min") (str (quot m 60) "h " (mod m 60) "m"))))

(defn- fmt-session-start
  "User-local session timestamp without seconds or fractional seconds."
  [ctx instant]
  (->> (t/in instant (shared/user-zone-id ctx))
       (t/format (t/formatter "MMM d, yyyy '·' h:mm a"))))

(defn- adjusted-beginning
  "Move a timer's beginning to change its displayed duration by delta seconds.
   A negative adjustment clamps at the latest valid beginning (now for a set,
   or the first set's beginning for a session)."
  [beginning latest-beginning delta-seconds]
  (let [candidate (.minusSeconds beginning (long delta-seconds))]
    (if (t/> candidate latest-beginning) latest-beginning candidate)))

;; Timers tick client-side off data-epoch-ms; the script and the formatter
;; are shared with the bouldering screen and the home overview.
(def ^:private tick-script shared/tick-script)

(def ^:private epoch-ms shared/epoch-ms)

;; Defaults used only for an exercise the user has never logged; once logged,
;; exercise-memory prefills what they did last time.
(def ^:private default-reps 12)
(def ^:private default-weight 0)
(def ^:private default-distance 0)
(def ^:private default-duration 0)

;; All form behavior wires up here off data attributes, per `[data-line-form]`
;; rather than per id, because the same fields render in the session form and
;; in every fragment htmx swaps into a set card: −/+ steppers (weight steps 5
;; lbs / 2.5 kg, distance 0.1 mi/km or 10 m, by unit), the unit toggles, and
;; the primary button label ('Log pullup × 12', only where `[data-line-primary]`
;; marks one).
;;
;; Unit toggles are keyed by `data-unit-field` so weight and distance each
;; drive their own hidden `<field>-unit` input off one code path.
;;
;; `data-memory` opts a form into recall-on-select: picking an exercise fills
;; in its last-logged reps/weight/distance and their units, so repeat sets need
;; zero re-entry. The edit fragment deliberately omits it — correcting a
;; mis-picked exercise must not overwrite the values you are keeping.
(def ^:private form-script
  "(function(){
     function initLineForm(form){
       if(form.dataset.lineFormInit==='true') return;
       form.dataset.lineFormInit='true';
       function memOf(){ return form.dataset.memory?JSON.parse(form.dataset.memory):null; }
       var dReps=Number(form.dataset.defaultReps||0), dWeight=Number(form.dataset.defaultWeight||0);
       var dDistance=Number(form.dataset.defaultDistance||0);
       var sel=form.querySelector('select[name$=exercise-id]');
       var reps=form.querySelector('[name=reps]');
       var weight=form.querySelector('[name=weight]');
       var distance=form.querySelector('[name=distance]');
       var duration=form.querySelector('[name=duration]');
       var primary=form.querySelector('[data-line-primary]');
       function unitInput(field){ return form.querySelector('[name='+field+'-unit]'); }
       function unitOf(field){ var i=unitInput(field); return i?i.value:null; }
       function setUnit(field,u){ var i=unitInput(field); if(!i) return; i.value=u;
         form.querySelectorAll('[data-unit-field='+field+']').forEach(function(b){
           var on=b.dataset.unitBtn===u;
           b.classList.toggle('bg-neon-cyan',on); b.classList.toggle('text-black',on);
           b.classList.toggle('text-gray-500',!on); }); }
       function exLabel(){ if(!sel) return 'exercise';
         var o=sel.options[sel.selectedIndex]; return o?o.text:'exercise'; }
       function syncPrimary(){ if(!primary) return;
         primary.textContent='Log '+exLabel()+' \\u00d7 '+(parseInt(reps.value,10)||0); }
       if(sel){ sel.addEventListener('change',function(){
         var mem=memOf();
         if(mem){ var m=mem[sel.value]||{};
           if(reps) reps.value=(m.reps!=null?m.reps:dReps);
           if(weight) weight.value=(m.weight!=null?m.weight:dWeight);
           setUnit('weight',m.unit||'lbs');
           if(distance) distance.value=(m.distance!=null?m.distance:dDistance);
           setUnit('distance',m['distance-unit']||'miles');
           if(duration) duration.value=(m.duration!=null?m.duration:0); }
         syncPrimary(); }); }
       form.querySelectorAll('[data-unit-btn]').forEach(function(b){
         b.addEventListener('click',function(){
           setUnit(b.dataset.unitField,b.dataset.unitBtn); }); });
       form.querySelectorAll('[data-adjust]').forEach(function(b){
         b.addEventListener('click',function(){
           var p=b.dataset.adjust.split(':'); var name=p[0]; var dir=Number(p[1]);
           var i=form.querySelector('[name='+name+']');
           var step=1;
           if(name==='weight') step=(unitOf('weight')==='kg')?2.5:5;
           else if(name==='distance') step=(unitOf('distance')==='meters')?10:0.1;
           else if(name==='duration') step=5;
           var min=(name==='reps')?1:0;
           i.value=Math.max(min,Math.round(((parseFloat(i.value)||0)+dir*step)*100)/100);
           i.dispatchEvent(new Event('input',{bubbles:true}));
           syncPrimary(); }); });
       if(reps) reps.addEventListener('input',syncPrimary);
       syncPrimary();
     }
     function initLineForms(root){
       (root||document).querySelectorAll('[data-line-form]').forEach(initLineForm);
     }
     initLineForms(document);
     document.addEventListener('htmx:afterSettle',function(e){ initLineForms(e.target); });
     // The full exercise memory arrives after the shell (roadmap/098); hand
     // it to every form that recalls on select.
     function applyMemory(){
       var src=document.getElementById('wk-memory');
       if(!src||!src.dataset.memory) return;
       document.querySelectorAll('[data-line-form][data-memory]').forEach(function(f){
         f.dataset.memory=src.dataset.memory; });
     }
     document.addEventListener('htmx:afterSettle',function(e){
       if(e.target&&e.target.id==='wk-memory') applyMemory(); });
     // One inline editor open at a time. The exercise picker is the shared
     // CRUD component, which ids its container by field name, so two open
     // fragments would collide on that id and inline-create would swap into
     // the wrong one.
     document.addEventListener('htmx:beforeRequest',function(e){
       var t=e.detail&&e.detail.elt;
       if(!t||!t.hasAttribute('data-line-open')) return;
       var keep=document.querySelector(t.getAttribute('hx-target'));
       document.querySelectorAll('[data-line-mount]').forEach(function(m){
         if(m!==keep) m.innerHTML=''; });
     });
     document.addEventListener('click',function(e){
       var b=e.target.closest('[data-dismiss-mount]'); if(!b) return;
       var m=b.closest('[data-line-mount]'); if(m) m.innerHTML='';
     });
     var toggle=document.getElementById('wk-backfill-toggle');
     var card=document.getElementById('wk-form-card');
     var cancel=document.getElementById('wk-backfill-cancel');
     if(toggle&&card){ toggle.addEventListener('click',function(){
       card.classList.remove('hidden'); toggle.classList.add('hidden'); }); }
     if(cancel&&card&&toggle){ cancel.addEventListener('click',function(){
       card.classList.add('hidden'); toggle.classList.remove('hidden'); }); }
   })();")

(defn- memory-json
  "Per-exercise last-logged values keyed by exercise id, embedded as JSON for
   the recall-on-select script. Values are numbers/short enums, but cheshire
   handles any shape safely.

   Keys go over as written, so kebab-case ones reach the script as
   `m['distance-unit']` rather than `m.distanceUnit` — the alternative was
   naming a Clojure map key in camelCase to suit the reader."
  [by-exercise]
  (cheshire/generate-string
   (into {} (map (fn [[k v]] [(str k) v])) by-exercise)))

(defn- stepper-ctrl
  "−/+ flanking a borderless numeric input. Buttons use 44px-equivalent touch
   targets; their behavior (step size, clamping) wires up in form-script via
   data-adjust.

   `select-none` because tapping these fast enough to be useful otherwise
   starts selecting the label text. The matching half of that fix — not
   treating the second fast tap as a double-tap zoom — is a `touch-action`
   rule on every button in tailwind.css."
  [input-name value]
  (let [btn-class (str "w-11 h-11 shrink-0 flex items-center justify-center "
                       "rounded-lg border border-dark bg-dark-surface "
                       "text-gray-300 text-lg select-none")]
    [:div.flex.items-center.gap-1.5.shrink-0
     [:button {:type "button" :data-adjust (str input-name ":-1") :class btn-class} "−"]
     [:input {:type "number" :step "any" :name input-name :value value
              :data-original-value (str value)
              :class "w-16 text-center text-xl font-bold text-white bg-transparent border-none p-0 tabular-nums"}]
     [:button {:type "button" :data-adjust (str input-name ":1") :class btn-class} "+"]]))

(defn- unit-toggle
  "Segmented unit picker writing to a hidden `<field>-unit` input. One per
   measurement field; form-script keys the click handler off data-unit-field.

   `units` is `[[value label] ...]` rather than plain strings because the two
   come apart for distance: three spelled-out units plus a stepper overflow the
   row inside the inline-edit fragment at phone width, so they render as the
   conventional abbreviations while still submitting the schema's enum names."
  [field units selected]
  [:<>
   [:div {:class "inline-flex rounded-lg border border-dark p-0.5"}
    (for [[value label] units]
      [:button {:type "button" :data-unit-btn value :data-unit-field field
                :class (str "px-2.5 py-1 text-[11px] font-bold rounded-md select-none "
                            (if (= value selected) "bg-neon-cyan text-black" "text-gray-500"))}
       label])]
   [:input {:type "hidden" :name (str field "-unit") :value selected}]])

;; The session form and the fragment forms must not both call their exercise
;; select "exercise-id": the shared picker derives its container DOM id from
;; the field name, and the session form stays in the DOM (merely hidden)
;; while a fragment is open. Distinct names keep both ids unique.
(def ^:private session-field-name "exercise-id")
(def ^:private fragment-field-name "line-exercise-id")

;; The schema's unit enums, as the forms submit them. Kept as lookups so an
;; unexpected param can't become a keyword that fails malli at write time.
(def ^:private weight-units {"lbs" :lbs "kg" :kg})
(def ^:private distance-units {"miles" :miles "km" :km "meters" :meters})

(def ^:private default-distance-unit "miles")

(defn- line-fields
  "Exercise picker plus the reps, weight and distance rows — the body every
   form that writes a line shares.

   Distance sits inline with the other two rather than behind a disclosure:
   the whole reason it is here is that reaching it used to mean loading the
   full CRUD edit form, and a row you have to reveal first is only marginally
   better than one you have to navigate to. A zero reads as 'not applicable'
   and is stored as no value, the same convention weight already uses for
   bodyweight, so the extra row costs a lifter nothing. Duration follows the
   same rule: seconds held on this one exercise, zero for none."
  [{:keys [field-name exercise-id reps weight unit distance distance-unit
           duration exercises]} ctx]
  [:<>
   [:div {:class "text-[10px] font-semibold tracking-widest text-gray-500 mb-2"} "EXERCISE"]
   ;; Shared inline-create picker rather than a hand-rolled select, so
   ;; discovering a missing movement mid-workout follows the same flow as
   ;; everywhere else (roadmap/048-inline-entity-creation.md Phase 2).
   [:div.mb-5
    (inputs/inline-create-select
     {:field-name         field-name
      :related-entity-str "exercise"
      :required?          true
      :value              exercise-id
      :options            (picker-options exercises)}
     ctx)]
   [:div.flex.items-center.justify-between.gap-3.py-2
    [:span {:class "text-[10px] font-semibold tracking-widest text-gray-500"} "REPS"]
    (stepper-ctrl "reps" (str reps))]
   [:div.flex.items-center.justify-between.gap-2.py-2
    [:div.flex.flex-wrap.items-center.gap-1.5.min-w-0
     [:span {:class "text-[10px] font-semibold tracking-widest text-gray-500"} "WEIGHT"]
     (unit-toggle "weight" [["lbs" "lbs"] ["kg" "kg"]] unit)]
    (stepper-ctrl "weight" (str weight))]
   [:div.flex.items-center.justify-between.gap-2.py-2
    [:div.flex.flex-wrap.items-center.gap-1.5.min-w-0
     [:span {:class "text-[10px] font-semibold tracking-widest text-gray-500"} "DIST"]
     (unit-toggle "distance" [["miles" "mi"] ["km" "km"] ["meters" "m"]]
                  (or distance-unit default-distance-unit))]
    (stepper-ctrl "distance" (str (or distance 0)))]
   [:div.flex.items-center.justify-between.gap-3.py-2
    [:span {:class "text-xs font-semibold tracking-widest text-gray-500"} "SECS"]
    (stepper-ctrl "duration" (str (or duration default-duration)))]])

(defn- log-form
  "The main log form: shared line fields and a primary button that names its
   payload ('Log pullup × 12').

   `action` decides what the primary submit means. Against the session it
   lands the line in the running set and closes it — or backfills an
   auto-started set when none is running. Against a set id it only writes the
   line, because that set's clock is already stopped and correct."
  [{:keys [action superset? stop-set?]} exercises memory ctx]
  (let [{:keys [by-exercise last]} memory
        ex-by-id (into {} (map (juxt :xt/id identity)) exercises)
        sel-id   (or last (some-> exercises first :xt/id))
        sel-ex   (get ex-by-id sel-id)
        m        (get by-exercise sel-id)
        reps     (or (:reps m) default-reps)]
    (biff/form
     {:id "wk-line-form" :data-line-form true
      :action action, :method "post"
      :data-memory (memory-json by-exercise)
      :data-default-reps default-reps
      :data-default-weight default-weight
      :data-default-distance default-distance}
     (line-fields {:field-name    session-field-name
                   :exercise-id   sel-id
                   :reps          reps
                   :weight        (or (:weight m) default-weight)
                   :unit          (or (:unit m) "lbs")
                   :distance      (or (:distance m) default-distance)
                   :distance-unit (or (:distance-unit m) default-distance-unit)
                   :duration      (or (:duration m) default-duration)
                   :exercises     exercises}
                  ctx)
     [:div.flex.flex-col.gap-2.mt-4
      [:button (cond-> {:id "wk-log-primary" :data-line-primary true :type "submit"
                        :class "w-full py-4 px-3 rounded-xl text-sm leading-5 font-bold bg-neon-cyan text-black whitespace-normal break-words overflow-hidden"}
                 stop-set? (assoc :name "stop-set" :value "true"))
       (str "Log " (:exercise/label sel-ex) " × " reps)]
      (when superset?
        [:button {:type "submit"
                  :class "w-full py-3 rounded-lg text-xs font-semibold border border-dark text-gray-400 bg-transparent"}
         "Log + keep timing (superset)"])])))

(defn- line-entry-form
  "Fragment form for writing one line outside the recording flow: adding to a
   set that already ended, or correcting one that is already there. Never
   touches the set's interval, so describing a set later costs its timing
   nothing."
  [{:keys [action submit-label exercise-id reps weight unit distance
           distance-unit duration memory delete-action exercises]} ctx]
  [:div {:class "mt-2.5 rounded-lg border border-dark bg-dark p-3 min-w-0"}
   (biff/form
    (cond-> {:data-line-form true :action action :method "post"}
      memory (assoc :data-memory (memory-json memory)
                    :data-default-reps default-reps
                    :data-default-weight default-weight
                    :data-default-distance default-distance))
    (line-fields {:field-name    fragment-field-name
                  :exercise-id   exercise-id
                  :reps          reps
                  :weight        weight
                  :unit          unit
                  :distance      distance
                  :distance-unit distance-unit
                  :duration      duration
                  :exercises     exercises}
                 ctx)
    [:div.flex.items-center.gap-2.mt-3
     [:button {:type "submit"
               :class "flex-1 py-3 rounded-lg text-xs font-bold bg-neon-cyan text-black"}
      submit-label]
     [:button {:type "button" :data-dismiss-mount true
               :class "px-4 py-3 rounded-lg text-xs font-semibold border border-dark text-gray-400 bg-transparent"}
      "Cancel"]])
   (when delete-action
     (biff/form {:action delete-action :method "post" :class "mt-2.5"}
                [:button {:type "submit"
                          :class "text-[11px] text-red-400 bg-transparent border-none p-0"}
                 "Delete line"]))])

(def ^:private log-region-id "wk-log-region")

(defn- log-form-skeleton
  "The log form in outline: picker, the four stepper rows, primary button."
  []
  [:div (deferred/skeleton-attrs log-region-id)
   [:div.h-3.w-16.rounded.bg-dark-border.animate-pulse.opacity-60.mb-2]
   [:div.h-11.w-full.rounded-lg.bg-dark-border.animate-pulse.mb-5]
   (for [i (range 4)
         :let [delay (deferred/pulse-delay i)]]
     [:div.flex.items-center.justify-between.gap-3.py-2 {:key i}
      [:div.h-3.w-12.rounded.bg-dark-border.animate-pulse.opacity-60 {:style delay}]
      [:div.h-11.w-40.rounded-lg.bg-dark-border.animate-pulse {:style delay}]])
   [:div.h-14.w-full.rounded-xl.bg-dark-border.animate-pulse.mt-4]])

(defn- form-card
  "Card wrapping the log form. One component in three modes, because logging
   should look and read the same wherever you do it:

     :recording  a set is running — the primary logs the line and stops the
                 clock in one action
     :stopped    the clock is already stopped on a set with nothing on it —
                 the same form, same place, same primary button, now writing
                 into that set and leaving its interval alone
     :backfill   no set to speak of — hidden until the toggle reveals it,
                 then fabricates an auto-started set

   The :stopped mode is what makes 'stop the timer first' a real option
   rather than a dead end: the form does not move or change shape when the
   timer goes away.

   With `exercises` nil the card's body is a skeleton that the full page
   fills (see `active-session-view`). The card itself, its heading and the
   backfill Cancel stay in the shell, because the backfill toggle wires up
   to them once at load."
  [{:keys [mode session-id set-id]} exercises memory ctx]
  (let [backfill? (= mode :backfill)]
    [:div {:id "wk-form-card"
           :class (str "rounded-xl border border-dark bg-dark-surface p-4 sm:p-6 "
                       (when backfill? "hidden"))}
     [:div.flex.items-center.justify-between.gap-3.mb-4
      [:h2.text-sm.font-bold.text-white
       (if backfill? "Log a completed set" "Log exercise")]
      (when backfill?
        [:button {:id "wk-backfill-cancel" :type "button"
                  :class "text-xs text-gray-500 bg-transparent border-none"}
         "Cancel"])]
     (cond
       (nil? exercises)
       (log-form-skeleton)

       (seq exercises)
       [:div {:id log-region-id}
        (log-form {:action    (if (= mode :stopped)
                                (str "/app/exercise/set/" set-id "/line")
                                (str "/app/exercise/session/" session-id "/line"))
                   :superset? (= mode :recording)
                   :stop-set? (not= mode :stopped)}
                  exercises memory ctx)]

       ;; Guarded because log-form's primary button names the selected exercise
       ;; ("Log pullup × 12") and would render empty with none to select.
       :else
       [:div.space-y-2 {:id log-region-id}
        [:p.text-sm.text-gray-400 "No exercises yet."]
        (inputs/inline-create-trigger "exercise")])]))

(defn- duration-adjustment-controls
  "Compact forms that adjust a running timer by one minute in either
   direction. The server clamps negative elapsed time to zero."
  [action]
  [:div.flex.items-center.gap-2
   (for [[label seconds] [["−1m" -60] ["+1m" 60]]]
     ^{:key label}
     (biff/form
      {:action action :method "post" :class "inline"}
      [:button {:type "submit" :name "seconds" :value (str seconds)
                :class "px-3 py-2 rounded-lg text-xs font-semibold border border-dark text-gray-400 bg-transparent"
                :aria-label (str (if (neg? seconds) "Subtract" "Add")
                                 " one minute")}
       label]))])

(defn- running-set-panel
  "The recording hero card: pulsing dot, SET N · RECORDING, big live m:ss
   timer, restart/adjust/end controls, and chips for lines already logged in
   this set (the superset case)."
  [running set-n running-lines ex-by-id]
  (let [set-id (:xt/id running)]
    [:div {:class "rounded-xl border p-5"
           :style {:border-color "rgba(34,211,238,.3)"
                   :background "rgba(34,211,238,.05)"}}
     [:div.flex.items-center.justify-between.gap-3
      [:div.flex.items-center.gap-2.min-w-0
       [:span {:class "w-2 h-2 rounded-full bg-neon-cyan animate-pulse shrink-0"}]
       [:span {:class "text-[11px] font-semibold tracking-widest text-gray-400 truncate"}
        (str "SET " set-n " · RECORDING")]]
      ;; "Stop timer", not "End set": the set isn't finished with — it still
      ;; wants a line, and Resume can take the clock back.
      (biff/form {:action (str "/app/exercise/set/" set-id "/stop"), :method "post"}
                 [:button {:type "submit"
                           :class "px-3.5 py-2 rounded-lg text-xs font-semibold border border-dark text-gray-300 bg-transparent whitespace-nowrap"}
                  "Stop timer"])]
     [:div {:class "text-[46px] font-bold text-neon-cyan tabular-nums leading-tight mt-2"
            :data-epoch-ms (epoch-ms (:exercise-set/beginning running))} "…"]
     [:div.flex.flex-wrap.items-center.gap-2.mt-3
      (duration-adjustment-controls (str "/app/exercise/set/" set-id "/adjust"))
      (biff/form
       {:action (str "/app/exercise/set/" set-id "/restart")
        :method "post" :class "inline"}
       [:button {:type "submit"
                 :class "px-3 py-2 rounded-lg text-xs font-semibold border border-dark text-gray-300 bg-transparent"}
        "Restart timer"])]
     (when (seq running-lines)
       [:div {:class "flex flex-wrap gap-1.5 mt-3 min-w-0"}
        (for [line running-lines]
          [:span {:class "max-w-full text-[11px] text-gray-300 bg-dark-surface border border-dark rounded-md px-2.5 py-1 tabular-nums break-words"}
           (line-summary line ex-by-id)])])]))

(defn- stopped-set-panel
  "The counterpart to running-set-panel for a set whose clock has stopped with
   nothing logged on it. Same footprint, same place, drained of colour and
   with the timer frozen — so stopping mid-set reads as 'the clock is safe,
   now tell me what it was' rather than as the set having vanished."
  [ex-set set-n]
  (let [set-id (:xt/id ex-set)]
    [:div {:id "wk-stopped-panel"
           :class "rounded-xl border border-dark bg-dark-surface p-5"}
     [:div.flex.items-center.justify-between.gap-3
      [:div.flex.items-center.gap-2.min-w-0
       [:span {:class "w-2 h-2 rounded-full bg-gray-600 shrink-0"}]
       [:span {:class "text-[11px] font-semibold tracking-widest text-gray-400 truncate"}
        (str "SET " set-n " · STOPPED")]]
      (biff/form {:action (str "/app/exercise/set/" set-id "/resume"), :method "post"}
                 [:button {:type "submit"
                           :class "px-3.5 py-2 rounded-lg text-xs font-semibold border border-dark text-gray-300 bg-transparent whitespace-nowrap"}
                  "Resume timer"])]
     [:div {:class "text-[46px] font-bold text-gray-400 tabular-nums leading-tight mt-2"}
      (fmt-clock (:exercise-set/beginning ex-set) (:exercise-set/end ex-set))]
     [:p.text-xs.text-gray-500.mt-1
      "Clock stopped and saved. Log what you did below."]]))

;; Line rows and the add button fetch their form on demand instead of having
;; one rendered inline. The picker is a select over every exercise the user
;; owns — hundreds, after the Airtable import — so pre-rendering one per line
;; would put tens of thousands of options on a session page.
(defn- line-row
  "One logged line: exercise name left, detail right, tapping either swaps in
   an edit form beneath it."
  [line ex-by-id]
  (let [id (:xt/id line)]
    [:div.min-w-0
     [:button {:type "button" :data-line-open true
               :hx-get    (str "/app/exercise/line/" id "/edit")
               :hx-target (str "#wk-line-mount-" id)
               :hx-swap   "innerHTML"
               ;; hx-select is inheritable; unset it so htmx swaps the whole
               ;; fragment rather than hunting for an enclosing form's id.
               :hx-select "unset"
               :class "w-full flex items-start justify-between gap-3 min-w-0 text-left p-0 bg-transparent border-none cursor-pointer hover:text-neon-cyan"}
      [:span {:class "text-sm text-gray-200 min-w-0 break-words"}
       (get-in ex-by-id [(:exercise-line/exercise-id line) :exercise/label] "Unknown")]
      [:span {:class "text-xs text-gray-400 tabular-nums whitespace-nowrap"}
       (line-detail line)]]
     [:div {:id (str "wk-line-mount-" id) :data-line-mount true}]]))

(defn- add-line-affordance
  "'+ Add exercise' for a set. Loud on a set with no lines — that set is a
   timed interval with nothing to show for it — quiet once one is logged,
   where it only serves the after-the-fact superset."
  [set-id bare?]
  [:div {:class (if bare? "" "mt-2")}
   [:button {:type "button" :data-line-open true
             :hx-get    (str "/app/exercise/set/" set-id "/line/new")
             :hx-target (str "#wk-set-mount-" set-id)
             :hx-swap   "innerHTML"
             :hx-select "unset"
             :class (if bare?
                      "w-full py-2.5 rounded-lg text-xs font-semibold text-neon-cyan border border-dashed border-dark bg-transparent cursor-pointer"
                      "text-[11px] text-gray-500 p-0 bg-transparent border-none cursor-pointer")}
    "+ Add exercise"]
   [:div {:id (str "wk-set-mount-" set-id) :data-line-mount true}]])

(defn- set-card
  "One closed set in the history: SET N, bold m:ss duration, optional
   'backfilled' tag, resume/edit controls, then its lines and the add
   affordance. Every line and every set stays editable from here, so a
   workout can be timed honestly first and described afterwards."
  [{:keys [xt/id] :as ex-set} set-n set-lines ex-by-id {:keys [resumable?]}]
  [:div {:data-set-card (str id)
         :data-set-n    (str set-n)
         :class "rounded-xl border border-dark bg-dark-surface px-4 py-3.5 min-w-0 overflow-hidden"}
   [:div {:class "flex items-center gap-2.5 mb-2.5"}
    [:span {:class "text-[10px] font-semibold tracking-widest text-gray-500"}
     (str "SET " set-n)]
    [:span.text-xs.font-bold.text-gray-300.tabular-nums
     (when-let [end (:exercise-set/end ex-set)]
       (fmt-clock (:exercise-set/beginning ex-set) end))]
    (when (:exercise-set/auto-started ex-set)
      [:span {:class "text-[9px] font-semibold tracking-wider text-gray-500 border border-dark rounded px-1.5 py-0.5"
              :title "Set was backfilled at log time — its start time is not accurate."}
       "backfilled"])
    [:span.flex-1]
    ;; Both controls are flex items with their own line-height. A plain
    ;; `display:inline` form would inherit the row's strut instead of hugging
    ;; its button, dropping "resume" a couple of pixels below "edit".
    (when resumable?
      (biff/form {:action (str "/app/exercise/set/" id "/resume")
                  :method "post" :class "flex items-center"}
                 [:button {:type "submit"
                           :class "text-[11px] leading-none text-neon-cyan bg-transparent border-none p-0 cursor-pointer"
                           :title "Reopen this set's timer — for when you stopped it a beat early."}
                  "resume"]))
    [:a.link {:class "text-[11px] leading-none"
              :href (str "/app/crud/form/exercise-set/edit/" id
                         "?redirect=" (redirect-param))}
     "edit"]]
   (when (seq set-lines)
     [:div {:class "flex flex-col gap-1.5"}
      (for [line set-lines]
        ^{:key (:xt/id line)}
        (line-row line ex-by-id))])
   (add-line-affordance id (empty? set-lines))])

(defn- error-banner
  "Only one thing can go wrong on this screen that the user must see: a line
   submitted with no exercise chosen. Nothing is written and — the point of
   the message — no set is closed, so the entry is still recoverable."
  [ctx]
  (when (= "pick-exercise" (get-in ctx [:params :error]))
    [:div {:class "rounded-lg border border-red-400/30 px-4 py-3 text-xs text-red-400"}
     "Pick an exercise before logging. Nothing was saved, and the set was left exactly as it was."]))

(defn- session-memory
  "Exercise memory from this session's lines alone: free, since the view
   already read them, and exact for the repeat sets that follow a save."
  [lines]
  (memory-from-lines (->> (vals lines)
                          (apply concat)
                          (sort-by ::sm/created-at #(compare %2 %1)))))

(defn- memory-region
  "The full exercise memory as data for the recall-on-select script, or the
   placeholder the shell leaves for it."
  [memory]
  (if memory
    [:div {:id "wk-memory" :hidden true
           :data-memory (memory-json (:by-exercise memory))}]
    [:div (assoc (deferred/skeleton-attrs "wk-memory") :hidden true)]))

(defn- active-session-view
  "The live session. `full?` computes the exercise memory from recent
   history. The shell never does:

   - With lines logged, it prefills from this session's lines and leaves the
     memory to `?full=1`.
   - With none yet — straight after Start session, and through a first set —
     the form's default exercise depends on the full memory, so the whole log
     form waits for `?full=1` behind a skeleton. The page itself, and the
     Start set button that is the only thing to press there, do not."
  [ctx session full?]
  (let [session-id (:xt/id session)
        sets       (session-sets ctx session-id)
        set-n-of   (into {} (map-indexed (fn [i s] [(:xt/id s) (inc i)]) sets))
        running    (first (filter #(nil? (:exercise-set/end %)) sets))
        lines      (lines-by-set ctx (set (map :xt/id sets)))
        newest     (last sets)
        ;; The set you just stopped without saying what it was. It takes the
        ;; running set's place at the top rather than dropping into the
        ;; history, so the log form below it never moves — stopping the clock
        ;; costs you nothing but the clock.
        stopped    (when (and (nil? running)
                              (:exercise-set/end newest)
                              (empty? (get lines (:xt/id newest))))
                     newest)
        ;; Only the newest set can resume, and only with nothing else running
        ;; — reopening an older one would silently stretch its duration by
        ;; everything that has happened since. The stopped set carries its own
        ;; Resume in the panel above, so it doesn't need one in the history.
        resumable  (when (and (nil? running) (nil? stopped)) (:xt/id newest))
        done-sets  (cond->> (filter :exercise-set/end sets)
                     stopped (remove #(= (:xt/id %) (:xt/id stopped))))
        logged?    (boolean (seq (mapcat val lines)))
        form-later? (and (not full?) (not logged?))
        defer?     (and (not full?) logged?)
        ;; No lines means nothing on the page is labelled with an exercise,
        ;; so a deferred form needs neither the list nor the memory yet.
        exercises  (when-not form-later? (exercises-for-user ctx))
        ex-by-id   (into {} (map (juxt :xt/id identity)) exercises)
        memory     (cond form-later? nil
                         defer?      (session-memory lines)
                         :else       (exercise-memory ctx))
        n-sets     (count sets)]
    [:div.space-y-5
     (error-banner ctx)
     [:div.flex.items-start.justify-between.gap-3
      [:div.min-w-0
       [:h1.text-2xl.font-bold.text-white "Workout"]
       [:p.text-xs.text-gray-500.mt-1.tabular-nums
        "Session "
        [:span {:data-epoch-ms (epoch-ms (:exercise-session/beginning session))
                :data-fmt "session"} "…"]
        (str " · " n-sets (if (= 1 n-sets) " set" " sets"))]
       (when-let [location (not-empty (:exercise-session/location session))]
         [:p.text-xs.text-gray-400.mt-1.truncate {:title location} location])
       [:div.mt-2
        (duration-adjustment-controls
         (str "/app/exercise/session/" session-id "/adjust"))]]
      (biff/form {:action (str "/app/exercise/session/" session-id "/end"), :method "post"}
                 [:button {:type "submit"
                           :class "px-3.5 py-2 rounded-lg text-xs font-semibold text-red-400 bg-transparent border border-red-400/30 whitespace-nowrap"}
                  "End session"])]

     (cond
       running (running-set-panel running (get set-n-of (:xt/id running))
                                  (get lines (:xt/id running)) ex-by-id)
       stopped (stopped-set-panel stopped (get set-n-of (:xt/id stopped)))
       :else
       [:div {:class "flex flex-col gap-2.5"}
        (biff/form {:action (str "/app/exercise/session/" session-id "/set/start"), :method "post"}
                   [:button {:type "submit"
                             :class "w-full py-4 rounded-xl text-base font-bold bg-neon-cyan text-black"}
                    "Start set"])
        [:button {:id "wk-backfill-toggle" :type "button"
                  :class "w-full py-3 rounded-lg text-xs text-gray-500 border border-dashed border-dark bg-transparent"}
         "Forgot to start? Log a completed set"]])

     (form-card {:mode       (cond running :recording stopped :stopped :else :backfill)
                 :session-id session-id
                 :set-id     (:xt/id stopped)}
                exercises memory ctx)

     ;; Only in the stopped state: the primary action is the log form above,
     ;; so moving on without describing the set has to stay possible but must
     ;; not compete with it.
     (when stopped
       (biff/form {:action (str "/app/exercise/session/" session-id "/set/start"), :method "post"}
                  [:button {:type "submit"
                            :class "w-full py-3 rounded-lg text-xs font-semibold border border-dark text-gray-400 bg-transparent"}
                   "Skip — start next set"]))

     [:div
      [:div.flex.items-baseline.gap-3.mb-3
       [:h2 {:class "text-[11px] font-bold tracking-widest text-gray-400"} "THIS SESSION"]
       [:span {:class "flex-1 h-px bg-dark-border"}]
       [:span.text-xs.text-gray-500.tabular-nums
        (str (count done-sets) (if (= 1 (count done-sets)) " set" " sets"))]]
      (if (seq done-sets)
        [:div {:class "flex flex-col gap-2.5"}
         (for [ex-set (reverse done-sets)]
           ^{:key (:xt/id ex-set)}
           (set-card ex-set (get set-n-of (:xt/id ex-set))
                     (get lines (:xt/id ex-set)) ex-by-id
                     {:resumable? (= resumable (:xt/id ex-set))}))]
        (when-not (or running stopped)
          [:div {:class "rounded-xl border border-dashed border-dark p-7 text-center text-xs text-gray-500"}
           "Nothing logged yet — hit Start set when you begin."]))]

     [:div.pt-4
      [:a.link.text-xs {:href (str "/app/crud/form/exercise-session/edit/" session-id
                                   "?redirect=" (redirect-param))}
       "edit session"]]
     (memory-region (when full? memory))
     (when-not full?
       (deferred/loader ctx {:region-ids (cond-> ["wk-memory"]
                                           form-later? (conj log-region-id))}))
     [:script (biff/unsafe (str tick-script "\n" form-script))]]))

(defn- recent-session-card
  "Recent-session link with a local timestamp and compact workout totals."
  [ctx session sets lines-by-set]
  (let [all-lines  (mapcat #(get lines-by-set (:xt/id %)) sets)
        total-reps (reduce + 0 (keep :exercise-line/reps all-lines))
        end        (:exercise-session/end session)
        duration   (when end
                     (fmt-session-len (:exercise-session/beginning session) end))
        location   (:exercise-session/location session)]
    [:a.block.no-underline
     {:href (str screen-url "/" (:xt/id session) "/summary")}
     [:div {:class "rounded-lg border border-dark bg-dark-surface hover:border-neon-cyan p-3 min-w-0"}
      [:div.flex.items-start.justify-between.gap-3.min-w-0
       [:span {:class "text-sm text-gray-200 font-semibold min-w-0 break-words"}
        (fmt-session-start ctx (:exercise-session/beginning session))]
       (when-not (str/blank? location)
         [:span.text-xs.text-gray-500.truncate.shrink.min-w-0
          {:title location}
          location])]
      (when-let [label (not-empty (:exercise-session/label session))]
        [:div.text-xs.text-gray-400.mt-1.break-words label])
      [:div.flex.flex-wrap.items-center.gap-x-2.gap-y-1.mt-1.text-xs.text-gray-500.tabular-nums
       [:span (str (count sets) (if (= 1 (count sets)) " set" " sets"))]
       [:span "·"]
       [:span (str total-reps " reps")]
       (when duration
         [:<>
          [:span "·"]
          [:span duration]])]]]))

(defn- recent-sessions
  "The idle screen's recent session cards, read from the last five sessions."
  [{:keys [biff/db session] :as ctx}]
  (let [user-id      (:uid session)
        recent       (queries/recent-sessions-for-user db user-id 5)
        recent-sets  (queries/sets-for-sessions db user-id (map :xt/id recent))
        sets-by-sess (group-by :exercise-set/session-id recent-sets)
        lines-by-set (group-by :exercise-line/set-id
                               (queries/lines-for-sets db user-id
                                                       (set (map :xt/id recent-sets))))]
    [:div {:id "wk-recent-sessions"}
     (when (seq recent)
       [:div.space-y-2
        [:h2 {:class "text-[11px] font-bold tracking-widest text-gray-400"} "RECENT SESSIONS"]
        (for [s recent]
          ^{:key (:xt/id s)}
          (recent-session-card ctx s (get sets-by-sess (:xt/id s)) lines-by-set))])]))

(defn- recent-sessions-skeleton
  "Recent session cards in outline while their totals load."
  []
  [:div (deferred/skeleton-attrs "wk-recent-sessions")
   [:div.space-y-2
    [:h2 {:class "text-[11px] font-bold tracking-widest text-gray-400"} "RECENT SESSIONS"]
    (for [i (range 3)
          :let [delay (deferred/pulse-delay i)]]
      [:div {:key i :class "rounded-lg border border-dark bg-dark-surface p-3 space-y-2"}
       [:div.flex.items-center.justify-between.gap-3
        [:div.h-4.w-40.rounded.bg-dark-border.animate-pulse {:style delay}]
        [:div.h-3.w-16.rounded.bg-dark-border.animate-pulse.opacity-60 {:style delay}]]
       [:div.h-3.w-32.rounded.bg-dark-border.animate-pulse.opacity-60 {:style delay}]])]])

(defn- idle-view
  "Start-a-session form. `full?` includes the recent sessions; the shell
   leaves them to `?full=1`."
  [{:keys [biff/db session] :as ctx} full?]
  (let [locations (queries/distinct-field-values
                   db (:uid session) :exercise-session :exercise-session/location)]
    [:div.space-y-6
     [:h1.text-2xl.font-bold.text-white "Workout"]
     (biff/form {:action "/app/exercise/session/start", :method "post"}
                [:div {:class "text-[10px] font-semibold tracking-widest text-gray-500 mb-2"}
                 "LOCATION (OPTIONAL)"]
                [:input {:type "text" :name "location" :list "wk-locations"
                         :autocomplete "off" :data-original-value ""
                         :class "form-input w-full mb-3"
                         :placeholder "Gym, home, park…"}]
                (when (seq locations)
                  [:datalist {:id "wk-locations"}
                   (for [location locations]
                     [:option {:value location}])])
                [:button {:type "submit"
                          :class "w-full py-4 rounded-xl text-base font-bold bg-neon-cyan text-black"}
                 "Start session"])
     (if full?
       (recent-sessions ctx)
       [:<>
        (recent-sessions-skeleton)
        (deferred/loader ctx {:region-ids ["wk-recent-sessions"]})])]))

(defn- stat-tile
  [label value]
  [:div {:class "rounded-lg border border-dark bg-dark-surface px-4 py-3"}
   [:div {:class "text-[10px] tracking-widest text-gray-500"} label]
   [:div.text-xl.font-bold.text-white.tabular-nums.mt-0.5 value]])

(defn- fmt-thousands [n] (format "%,d" (long n)))

(defn- session-summary-view
  "Read-only recap of one session: headline stats plus every set with its
   lines, so a finished workout is legible at a glance without paging through
   generic CRUD records."
  [ctx session]
  (let [session-id (:xt/id session)
        sets       (session-sets ctx session-id)
        lines-map  (lines-by-set ctx (set (map :xt/id sets)))
        exercises  (exercises-for-user ctx)
        ex-by-id   (into {} (map (juxt :xt/id identity)) exercises)
        all-lines  (mapcat val lines-map)
        total-reps (reduce + 0 (keep :exercise-line/reps all-lines))
        volume     (->> all-lines
                        (filter #(and (:exercise-line/reps %) (:exercise-line/weight %)))
                        (group-by #(some-> (:exercise-line/weight-unit %) name))
                        (map (fn [[unit ls]]
                               (str (fmt-thousands
                                     (reduce + 0 (map #(* (:exercise-line/reps %)
                                                          (:exercise-line/weight %)) ls)))
                                    " " (or unit "lbs"))))
                        (str/join " · "))
        ended      (:exercise-session/end session)
        duration   (when ended (fmt-session-len (:exercise-session/beginning session) ended))]
    [:div.space-y-6
     (error-banner ctx)
     [:div
      [:a.link.text-xs {:href screen-url} "← workout"]
      [:h1.text-2xl.font-bold.text-white.mt-2
       (or (:exercise-session/label session) "Workout session")]
      [:p.text-sm.text-gray-400.mt-1
       (str (fmt-session-start ctx (:exercise-session/beginning session))
            (if ended (str " · " duration) " · in progress"))]]
     (when-let [location (not-empty (:exercise-session/location session))]
       [:p.text-sm.text-gray-400 location])

     [:div {:class "grid grid-cols-2 sm:grid-cols-4 gap-3"}
      (stat-tile "SETS" (str (count sets)))
      (stat-tile "LINES" (str (count all-lines)))
      (stat-tile "TOTAL REPS" (str total-reps))
      (stat-tile "VOLUME" (if (str/blank? volume) "—" volume))]

     [:div
      [:div.flex.items-baseline.gap-3.mb-3
       [:h2 {:class "text-[11px] font-bold tracking-widest text-gray-400"} "SETS"]
       [:span {:class "flex-1 h-px bg-dark-border"}]]
      (if (seq sets)
        [:div {:class "flex flex-col gap-2.5"}
         (for [[i ex-set] (map-indexed vector sets)]
           ^{:key (:xt/id ex-set)}
           (set-card ex-set (inc i) (get lines-map (:xt/id ex-set)) ex-by-id {}))]
        [:div {:class "rounded-xl border border-dashed border-dark p-7 text-center text-xs text-gray-500"}
         "No sets in this session."])]

     [:div.pt-2
      [:a.link.text-xs {:href (str "/app/crud/form/exercise-session/edit/" session-id
                                   "?redirect=" (redirect-param))}
       "edit session"]]
     ;; A finished session still gets the line editors — fixing a workout you
     ;; logged badly is exactly what this page is for.
     [:script (biff/unsafe form-script)]]))

(defn session-summary-page
  [{:keys [session] :as ctx}]
  (let [entity-id (java.util.UUID/fromString (:id (:path-params ctx)))
        sess      (queries/get-entity-for-user (:biff/db ctx) entity-id
                                               (:uid session) :exercise-session)]
    (ui/page
     ctx
     (layout/page-shell
      ctx {:width :narrow}
      (if sess
        (session-summary-view ctx sess)
        [:div
         [:p.text-gray-400 "Session not found."]])))))

(defn- workout-screen
  [ctx full?]
  (let [session (open-session ctx)]
    (ui/page
     ctx
     (layout/page-shell
      ctx {:width :narrow}
      (if session
        (active-session-view ctx session full?)
        (idle-view ctx full?))))))

(def workout-page
  "GET /app/exercise/session — the live session or the start form at once;
   exercise memory or recent sessions from `?full=1` (see `deferred`)."
  (deferred/handler {:shell #(workout-screen % false)
                     :full  #(workout-screen % true)}))

(defn- redirect-home
  []
  {:status 303 :headers {"location" screen-url}})

(defn- redirect-back
  "303 to the exercise page the request came from, so a line edited on a
   session summary lands back on that summary rather than on the live screen.
   The referer is only trusted as far as 'a path under this feature'."
  [ctx & {:keys [error]}]
  (let [path (some-> (get-in ctx [:headers "referer"])
                     (as-> r (try (.getPath (java.net.URI. r))
                                  (catch Exception _ nil)))
                     (as-> p (when (and p (str/starts-with? p "/app/exercise/")) p)))]
    {:status  303
     :headers {"location" (cond-> (or path screen-url)
                            error (str "?error=" error))}}))

(defn- owned-entity
  [{:keys [biff/db session path-params]} entity-key]
  (when-let [entity-id (some-> (:id path-params) parse-uuid)]
    (queries/get-entity-for-user db entity-id (:uid session) entity-key)))

(defn- fragment
  "200 with a bare HTML fragment — no page shell — for the htmx swaps."
  [ctx body]
  {:status 200 :headers {"content-type" "text/html"} :body (ui/fragment ctx body)})

(defn start-session!
  [{:keys [session params] :as ctx}]
  (when-not (open-session ctx)
    (let [location (some-> (:location params) str/trim not-empty)]
      (mutations/create-entity!
       ctx
       {:entity-key :exercise-session
        :data (cond-> {:user/id (:uid session)
                       :exercise-session/beginning (t/now)}
                location (assoc :exercise-session/location location))})))
  (redirect-home))

(defn end-session!
  [ctx]
  (when-let [sess (owned-entity ctx :exercise-session)]
    ;; close any running set along with the session
    (doseq [ex-set (session-sets ctx (:xt/id sess))
            :when (nil? (:exercise-set/end ex-set))]
      (mutations/update-entity! ctx {:entity-key :exercise-set
                                     :entity-id (:xt/id ex-set)
                                     :data {:exercise-set/end (t/now)
                                            :exercise-set/auto-ended true}}))
    (when (nil? (:exercise-session/end sess))
      (mutations/update-entity! ctx {:entity-key :exercise-session
                                     :entity-id (:xt/id sess)
                                     :data {:exercise-session/end (t/now)}})))
  (redirect-home))

(defn start-set!
  [{:keys [session] :as ctx}]
  (when-let [sess (owned-entity ctx :exercise-session)]
    (when (empty? (->> (session-sets ctx (:xt/id sess))
                       (filter #(nil? (:exercise-set/end %)))))
      (mutations/create-entity! ctx {:entity-key :exercise-set
                                     :data {:user/id (:uid session)
                                            :exercise-set/session-id (:xt/id sess)
                                            :exercise-set/beginning (t/now)}})))
  (redirect-home))

(defn stop-set!
  "Stop the clock and record nothing. The set drops into the history asking to
   be described — which is the whole point: the interval stays honest because
   no picker stood between finishing the work and stopping the timer."
  [ctx]
  (when-let [ex-set (owned-entity ctx :exercise-set)]
    (when (nil? (:exercise-set/end ex-set))
      (mutations/update-entity! ctx {:entity-key :exercise-set
                                     :entity-id (:xt/id ex-set)
                                     :data {:exercise-set/end (t/now)}})))
  (redirect-home))

(defn resume-set!
  "Reopen a set you stopped a beat early, clearing its end so the timer picks
   up from the original beginning.

   Guarded three ways, because each failure would corrupt an interval rather
   than merely annoy: the session must still be open (a finished session has
   no running state to return to), nothing else may be running (two open sets
   would make 'the running set' ambiguous), and only the newest set qualifies
   (reopening an older one would absorb everything logged since into its
   duration). Also clears auto-ended — that flag says the end was fabricated
   by End session, which is no longer the story once you reopen it."
  [{:keys [biff/db session] :as ctx}]
  (when-let [ex-set (owned-entity ctx :exercise-set)]
    (let [sets (session-sets ctx (:exercise-set/session-id ex-set))
          sess (queries/get-entity-for-user db (:exercise-set/session-id ex-set)
                                            (:uid session) :exercise-session)]
      (when (and sess
                 (nil? (:exercise-session/end sess))
                 (every? :exercise-set/end sets)
                 (= (:xt/id ex-set) (:xt/id (last sets))))
        (mutations/update-entity!
         ctx
         {:entity-key :exercise-set
          :entity-id  (:xt/id ex-set)
          :data       {:exercise-set/end        :db/dissoc
                       :exercise-set/auto-ended :db/dissoc}}))))
  (redirect-home))

(def ^:private allowed-duration-adjustments #{-60 60})

(defn- requested-adjustment
  [params]
  (let [seconds (parse-int* (:seconds params))]
    (when (allowed-duration-adjustments seconds) seconds)))

(defn- adjust-session!
  [{:keys [params] :as ctx}]
  (when-let [sess (owned-entity ctx :exercise-session)]
    (when-let [seconds (and (nil? (:exercise-session/end sess))
                            (requested-adjustment params))]
      (let [now         (t/now)
            first-set   (first (session-sets ctx (:xt/id sess)))
            latest-start (or (:exercise-set/beginning first-set) now)]
        (mutations/update-entity!
         ctx
         {:entity-key :exercise-session
          :entity-id (:xt/id sess)
          :data {:exercise-session/beginning
                 (adjusted-beginning (:exercise-session/beginning sess)
                                     latest-start seconds)}}))))
  (redirect-home))

(defn- restart-set!
  [ctx]
  (when-let [ex-set (owned-entity ctx :exercise-set)]
    (when (nil? (:exercise-set/end ex-set))
      (mutations/update-entity!
       ctx
       {:entity-key :exercise-set
        :entity-id (:xt/id ex-set)
        :data {:exercise-set/beginning (t/now)}})))
  (redirect-home))

(defn- adjust-set!
  [{:keys [params] :as ctx}]
  (when-let [ex-set (owned-entity ctx :exercise-set)]
    (when-let [seconds (and (nil? (:exercise-set/end ex-set))
                            (requested-adjustment params))]
      (let [now (t/now)]
        (mutations/update-entity!
         ctx
         {:entity-key :exercise-set
          :entity-id (:xt/id ex-set)
          :data {:exercise-set/beginning
                 (adjusted-beginning (:exercise-set/beginning ex-set)
                                     now seconds)}}))))
  (redirect-home))

(defn- line-params
  "Exercise, reps and weight from any of the line forms. The session form and
   the fragment forms name their select differently (see the field-name defs)
   so their DOM ids can coexist; both land here.

   A blank or malformed exercise id yields nil rather than throwing — the
   handlers treat that as 'ask again', never as 'write a line with no
   exercise'. Zero weight means bodyweight and zero distance means the
   movement isn't measured that way; both are stored as no value at all, and
   an unrecognized unit falls back to the field's default rather than reaching
   the schema's enum as a keyword that fails validation at write time. A unit
   is only carried when its measurement is, so a bodyweight line does not
   record that it was bodyweight in pounds."
  [params]
  (let [raw      (or (not-empty (str/trim (str (get params (keyword fragment-field-name)))))
                     (not-empty (str/trim (str (get params (keyword session-field-name))))))
        w        (parse-num* (:weight params))
        weight   (when (and w (pos? w)) w)
        d        (parse-num* (:distance params))
        distance (when (and d (pos? d)) d)
        s        (parse-num* (:duration params))
        duration (when (and s (pos? s) (Double/isFinite s)) s)]
    {:exercise-id   (some-> raw parse-uuid)
     :reps          (parse-int* (:reps params))
     :weight        weight
     :unit          (when weight (get weight-units (:weight-unit params) :lbs))
     :distance      distance
     :distance-unit (when distance
                      (get distance-units (:distance-unit params) :miles))
     :duration      duration}))

(defn- line-doc
  "The document a line form describes, ready for create-entity!."
  [user-id set-id {:keys [exercise-id reps weight unit distance distance-unit
                          duration]}]
  (cond-> {:user/id                   user-id
           :exercise-line/set-id      set-id
           :exercise-line/exercise-id exercise-id}
    reps          (assoc :exercise-line/reps reps)
    weight        (assoc :exercise-line/weight weight)
    unit          (assoc :exercise-line/weight-unit unit)
    distance      (assoc :exercise-line/distance distance)
    distance-unit (assoc :exercise-line/distance-unit distance-unit)
    duration      (assoc :exercise-line/duration-seconds duration)))

(defn add-line!
  "Record a line against the session's running set. The primary submit also
   ends the set (the common one-exercise-per-set case); the secondary leaves
   it open for supersets. With no set running, one is backfilled flagged
   auto-started and closed immediately — its beginning is fabricated, its
   end (the log moment) is not.

   With no exercise chosen this writes nothing and — the part that used to be
   wrong — ends nothing. Closing the set on a submit we cannot record threw
   away the reps and weight along with any chance of noticing."
  [{:keys [session params] :as ctx}]
  (if-let [sess (owned-entity ctx :exercise-session)]
    (let [{:keys [exercise-id] :as line} (line-params params)]
      (if-not exercise-id
        (redirect-back ctx :error "pick-exercise")
        (let [running (->> (session-sets ctx (:xt/id sess))
                           (filter #(nil? (:exercise-set/end %)))
                           first)
              stop?   (or (nil? running) (= "true" (:stop-set params)))
              set-id  (or (:xt/id running)
                          (mutations/create-entity!
                           ctx
                           {:entity-key :exercise-set
                            :data {:user/id (:uid session)
                                   :exercise-set/session-id (:xt/id sess)
                                   :exercise-set/beginning (t/now)
                                   :exercise-set/auto-started true}}))]
          (mutations/create-entity!
           ctx {:entity-key :exercise-line
                :data       (line-doc (:uid session) set-id line)})
          (when stop?
            (mutations/update-entity! ctx {:entity-key :exercise-set
                                           :entity-id set-id
                                           :data {:exercise-set/end (t/now)}}))
          ;; the reloaded form prefills from exercise-memory (DB-derived), so
          ;; no need to round-trip the entered values through the query string
          (redirect-home))))
    (redirect-home)))

(defn new-line-fragment
  "The add-a-line form for one existing set, prefilled from exercise memory."
  [ctx]
  (if-let [ex-set (owned-entity ctx :exercise-set)]
    (let [{:keys [by-exercise last]} (exercise-memory ctx)
          exercises (exercises-for-user ctx)
          sel-id    (or last (some-> exercises first :xt/id))
          m         (get by-exercise sel-id)]
      (fragment ctx
                (line-entry-form
                 {:action        (str "/app/exercise/set/" (:xt/id ex-set) "/line")
                  :submit-label  "Add to set"
                  :exercise-id   sel-id
                  :reps          (or (:reps m) default-reps)
                  :weight        (or (:weight m) default-weight)
                  :unit          (or (:unit m) "lbs")
                  :distance      (or (:distance m) default-distance)
                  :distance-unit (or (:distance-unit m) default-distance-unit)
                  :duration      (or (:duration m) default-duration)
                  :memory        by-exercise
                  :exercises     exercises}
                 ctx)))
    (fragment ctx [:p.text-xs.text-gray-500 "Set not found."])))

(defn add-line-to-set!
  "Write a line into a set that already exists. Deliberately leaves the set's
   beginning and end untouched: this is the path for describing a set you
   already timed, and re-dating it would defeat the point."
  [{:keys [session params] :as ctx}]
  (if-let [ex-set (owned-entity ctx :exercise-set)]
    (let [{:keys [exercise-id] :as line} (line-params params)]
      (if exercise-id
        (do (mutations/create-entity!
             ctx {:entity-key :exercise-line
                  :data       (line-doc (:uid session) (:xt/id ex-set) line)})
            (redirect-back ctx))
        (redirect-back ctx :error "pick-exercise")))
    (redirect-back ctx)))

(defn edit-line-fragment
  "The correct-this-line form. Carries no exercise memory, so swapping a
   mis-picked exercise keeps the reps and weight you already had right."
  [ctx]
  (if-let [line (owned-entity ctx :exercise-line)]
    (fragment ctx
              (line-entry-form
               {:action        (str "/app/exercise/line/" (:xt/id line))
                :submit-label  "Save"
                :exercise-id   (:exercise-line/exercise-id line)
                :reps          (or (:exercise-line/reps line) default-reps)
                :weight        (or (:exercise-line/weight line) default-weight)
                :unit          (or (some-> (:exercise-line/weight-unit line) name) "lbs")
                :distance      (or (:exercise-line/distance line) default-distance)
                :distance-unit (or (some-> (:exercise-line/distance-unit line) name)
                                   default-distance-unit)
                :duration      (or (:exercise-line/duration-seconds line)
                                   default-duration)
                :delete-action (str "/app/exercise/line/" (:xt/id line) "/delete")
                :exercises     (exercises-for-user ctx)}
               ctx))
    (fragment ctx [:p.text-xs.text-gray-500 "Line not found."])))

(defn update-line!
  "Rewrite a line's exercise, reps, weight and distance. Cleared fields are
   dissoc'd rather than left behind, so dropping the weight off a line really
   does make it bodyweight instead of silently keeping the old number, and
   zeroing a distance really does remove it."
  [{:keys [params] :as ctx}]
  (if-let [line (owned-entity ctx :exercise-line)]
    (let [{:keys [exercise-id reps weight unit distance distance-unit duration]}
          (line-params params)]
      (if exercise-id
        (do (mutations/update-entity!
             ctx
             {:entity-key :exercise-line
              :entity-id  (:xt/id line)
              :data       {:exercise-line/exercise-id    exercise-id
                           :exercise-line/reps           (or reps :db/dissoc)
                           :exercise-line/weight         (or weight :db/dissoc)
                           :exercise-line/weight-unit    (or unit :db/dissoc)
                           :exercise-line/distance       (or distance :db/dissoc)
                           :exercise-line/distance-unit  (or distance-unit :db/dissoc)
                           :exercise-line/duration-seconds (or duration :db/dissoc)}})
            (redirect-back ctx))
        (redirect-back ctx :error "pick-exercise")))
    (redirect-back ctx)))

(defn delete-line!
  [ctx]
  (when-let [line (owned-entity ctx :exercise-line)]
    (mutations/soft-delete-entity! ctx {:entity-key :exercise-line
                                        :entity-id  (:xt/id line)}))
  (redirect-back ctx))

(def routes
  ["/exercise" {}
   ["/session" {:get workout-page}]
   ["/session/:id/summary" {:get session-summary-page}]
   ["/session/start" {:post start-session!}]
   ["/session/:id/end" {:post end-session!}]
   ["/session/:id/adjust" {:post adjust-session!}]
   ["/session/:id/line" {:post add-line!}]
   ["/session/:id/set/start" {:post start-set!}]
   ["/set/:id/stop" {:post stop-set!}]
   ["/set/:id/resume" {:post resume-set!}]
   ["/set/:id/restart" {:post restart-set!}]
   ["/set/:id/adjust" {:post adjust-set!}]
   ["/set/:id/line/new" {:get new-line-fragment}]
   ["/set/:id/line" {:post add-line-to-set!}]
   ["/line/:id/edit" {:get edit-line-fragment}]
   ["/line/:id" {:post update-line!}]
   ["/line/:id/delete" {:post delete-line!}]])
