(ns tech.jgood.gleanmo.db.mutations
  "Every database write in the app. Define public functions with Tufte's
   `defnp` so each one gets its own span inside the request's `:handler` span
   on the performance dashboard; a plain `defn` write is invisible there."
  (:require
   [com.biffweb :as biff]
   [tech.jgood.gleanmo.db.queries :as queries]
   [tech.jgood.gleanmo.schema.meta :as sm]
   [tech.jgood.gleanmo.schema.rules :as rules]
   [tech.jgood.gleanmo.schema.utils :as schema-utils]
   [tick.core :as t]
   [taoensso.tufte :refer [defnp]]
   [xtdb.api :as xt]))

;; ---------------------------------------------------------------------------
;; Running-timer flag
;;
;; `<entity>/running` is derived here, on every write, rather than set by the
;; timer handlers. XTDB indexes presence, not absence, so "has a beginning and
;; no end" is a set difference over the entity's whole history; the sparse flag
;; turns it into one index lookup (see roadmap/071-timer-running-flag.md).
;;
;; Deriving it at the single mandatory write chokepoint is what keeps it
;; honest. Setting it in `start-timer`/`stop-timer` would turn a property that
;; cannot lie into one every future call site has to remember — the generic
;; CRUD edit form, `resume-set!`, imports, migrations and REPL writes all reach
;; the document without going near a timer handler. Here the flag stays derived
;; state; it just gets derived at write time instead of read time.
;;
;; Which entities participate is read off the schema (`running-flag-entities`),
;; not from a list in the app layer.
;; ---------------------------------------------------------------------------

(defn- running-config
  [entity-key]
  (get schema-utils/running-flag-entities entity-key))

(defn- running?
  [beginning end]
  (and (some? beginning) (nil? end)))

(defn- merged-value
  "Value of `k` once `data` has been merged into `stored`, honouring Biff's
   `:db/dissoc` sentinel."
  [stored data k]
  (if (contains? data k)
    (let [v (get data k)]
      (when-not (= :db/dissoc v) v))
    (get stored k)))

(defn- with-derived-running
  "Attach the derived `running` flag to the `data` of a partial update.

   `:db/op :update` merges `data` into the stored document, so the flag cannot
   be read off `data` alone: an update setting only `beginning` leaves `end` to
   the stored document, and one clearing `end` leaves `beginning` to it. When
   `data` touches either interval field we read the current document — a single
   by-id lookup — and derive from the merged result. An update touching neither
   field leaves the flag alone rather than paying for that read.

   The read takes a fresh snapshot, not ctx's `:biff/db`. `submit-tx` merges
   against a fresh one of its own (`assoc-db` overwrites `:biff/db` on the way
   in), and deriving from an older document than Biff merges into is precisely
   how the flag would go stale."
  [{:keys [biff.xtdb/node biff/db]} entity-key entity-id data]
  (if-let [{:keys [beginning-key end-key running-key]} (running-config
                                                        entity-key)]
    (if (or (contains? data beginning-key)
            (contains? data end-key))
      (let [stored (xt/entity (if node (xt/db node) db) entity-id)]
        (assoc data
               ;; `:db/dissoc`, never `false`. The flag is sparse by design —
               ;; XTDB indexes presence, not absence, so a stopped timer must
               ;; carry no attribute at all for the lookup to stay proportional
               ;; to the number of running timers rather than to history.
               ;; Writing `false` would leave every test green (the read
               ;; filters on `true`) while silently restoring the full scan.
               running-key (if (running? (merged-value stored data beginning-key)
                                         (merged-value stored data end-key))
                             true
                             :db/dissoc)))
      data)
    data))

(defnp entity-doc
  "Shape `data` into the document `create-entity!` would submit, without
   submitting it. Callers that need to validate before writing (e.g. inline
   create, which re-renders a form on failure instead of throwing) build the
   doc with this so their check sees exactly the meta fields that get stored.

   For timer entities that means the derived `running` flag too — `data` is the
   whole document on a create, so no read is needed."
  [entity-key data]
  (let [doc (merge {:xt/id          (random-uuid),
                    ::sm/type       entity-key,
                    ::sm/created-at (t/now)}
                   data)]
    (if-let [{:keys [beginning-key end-key running-key]} (running-config
                                                          entity-key)]
      (if (running? (get doc beginning-key) (get doc end-key))
        (assoc doc running-key true)
        (dissoc doc running-key))
      doc)))

;; ---------------------------------------------------------------------------
;; Write rules
;;
;; `schema.rules` holds the constraints malli cannot carry on a schema the CRUD
;; parser still understands. They are checked here, against the complete
;; document, so no write path can skip them. A violation throws before
;; anything is submitted; callers that render forms catch it with
;; `invalid-write?` and show `:errors` beside the fields.
;; ---------------------------------------------------------------------------

(defnp invalid-write?
  "True for the exception a rule violation throws."
  [e]
  (= ::invalid-write (:type (ex-data e))))

(defn- fresh-db
  [{:keys [biff.xtdb/node biff/db]}]
  (if node (xt/db node) db))

(defnp write-rule-errors
  "Check a complete document against write rules. `created` maps ids to
   documents created in the same transaction."
  [db created entity-key doc]
  (let [owner (:user/id doc)]
    (rules/write-errors
     entity-key doc
     {:owned-ids (fn [entity-type ids]
                   (into (queries/owned-entity-ids db owner entity-type ids)
                         (filter (fn [id]
                                   (let [target (get created id)]
                                     (and (= entity-type (::sm/type target))
                                          (= owner (:user/id target))
                                          (not (contains? target ::sm/deleted-at))))))
                         ids))})))

(defn- enforce-write-rules!
  [ctx created entity-key doc]
  (let [errors (write-rule-errors (fresh-db ctx) created entity-key doc)]
    (when (seq errors)
      (throw (ex-info (str "Invalid " (name entity-key))
                      {:type       ::invalid-write
                       :entity-key entity-key
                       :errors     errors})))))

(defn- merged-doc
  "The document an `:update` of `data` would produce."
  [stored data]
  (reduce-kv (fn [m k v]
               (if (= :db/dissoc v) (dissoc m k) (assoc m k v)))
             (or stored {})
             data))

;; Creates use Biff's `:db/op :create`, which adds `[::xt/match id nil]` to the
;; transaction: a create whose id already exists is refused at commit instead
;; of silently replacing that document, as a plain put would. The ids callers
;; preset (API batches, `write-entities!`) make this reachable.
;;
;; Biff reports the collision only through its exception message, so
;; `submit-creates!` turns that one exception into `::id-in-use`.

(def ^:private biff-create-collision
  "Attempted to create over an existing doc.")

(defnp id-in-use?
  "True for the exception a create over an existing id throws."
  [e]
  (= ::id-in-use (:type (ex-data e))))

(defn- submit-creates!
  [ctx tx]
  (try
    (biff/submit-tx ctx tx)
    (catch clojure.lang.ExceptionInfo e
      (if (= biff-create-collision (ex-message e))
        (throw (ex-info "An entity with this id already exists"
                        {:type ::id-in-use
                         :id   (get-in (ex-data e) [:tx-doc :xt/id])}
                        e))
        (throw e)))))

(defn- create-tx-op
  "Check write rules for, and build, the `:create` op for one entity."
  [ctx created [entity-key doc]]
  (when (rules/needs-check? entity-key doc)
    (enforce-write-rules! ctx created entity-key doc))
  (merge {:db/doc-type entity-key, :db/op :create} doc))

(defnp create-entity!
  "Create a new entity in the database. Throws `id-in-use?` if its id already
   exists."
  [ctx {:keys [entity-key data]}]
  (let [op (create-tx-op ctx {} [entity-key (entity-doc entity-key data)])]
    (submit-creates! ctx [op])
    (:xt/id op)))

(defn- update-tx-op
  "Check write rules for, and build, the `:update` op for one entity."
  [ctx created {:keys [entity-key entity-id data]}]
  (when (rules/needs-check? entity-key data)
    (enforce-write-rules! ctx created entity-key
                          (merged-doc (xt/entity (fresh-db ctx) entity-id)
                                      data)))
  (merge {:db/op       :update,
          :db/doc-type entity-key,
          ::sm/type    entity-key,
          :xt/id       entity-id}
         (with-derived-running ctx entity-key entity-id data)))

(defnp update-entity!
  "Update an existing entity in the database.

   `data` is merged into the stored document. For timer entities the derived
   `running` flag rides along whenever `data` touches an interval field, so
   every path — CRUD form included — maintains it without knowing it exists."
  [ctx {:keys [entity-id], :as spec}]
  (biff/submit-tx ctx [(update-tx-op ctx {} spec)])
  entity-id)

(defnp update-entities!
  "Update multiple existing entities in one transaction. Each spec takes the
   same shape as `update-entity!`. Returns the entity IDs in input order."
  [ctx entity-specs]
  (let [tx-ops (mapv #(update-tx-op ctx {} %) entity-specs)]
    (when (seq tx-ops)
      (biff/submit-tx ctx tx-ops))
    (mapv :entity-id entity-specs)))

(defnp write-entities!
  "Create and update entities in one transaction, so a batch lands whole or
   not at all. `creates` take the `create-entities!` spec shape and `updates`
   the `update-entities!` one. Creates may preset `:xt/id` in `data`, which lets
   an update or another create in the same batch refer to them."
  [ctx {:keys [creates updates]}]
  (let [docs       (mapv (fn [{:keys [entity-key data]}]
                           [entity-key (entity-doc entity-key data)])
                         creates)
        created    (into {} (map (fn [[_ doc]] [(:xt/id doc) doc])) docs)
        create-ops (mapv #(create-tx-op ctx created %) docs)
        tx-ops     (into create-ops (map #(update-tx-op ctx created %)) updates)]
    (when (seq tx-ops)
      (submit-creates! ctx tx-ops))
    {:created (mapv :xt/id create-ops)
     :updated (mapv :entity-id updates)}))

(defnp create-entities!
  "Create multiple entities in one transaction and return their IDs in input order."
  [ctx entity-specs]
  (:created (write-entities! ctx {:creates entity-specs})))

(defnp soft-delete-entity!
  "Soft-delete an entity by setting its deleted-at timestamp."
  [ctx {:keys [entity-key entity-id]}]
  (let [tx-op {:db/op          :update,
               :db/doc-type    entity-key,
               :xt/id          entity-id,
               ::sm/deleted-at (t/now)}]
    (biff/submit-tx ctx [tx-op])
    entity-id))

(defnp update-user!
  "Update user entity with provided data."
  [ctx user-id user-data]
  (let [tx-data (merge {:db/op       :update
                        :db/doc-type :user
                        :xt/id       user-id}
                       user-data)]
    (biff/submit-tx ctx [tx-data])
    user-id))

(defnp set-user-email!
  "Set `user-id`'s email to `email` and apply the rest of `user-data`, unless
   another user holds that exact address when the transaction commits.
   Returns true when written, false when the address was taken."
  [ctx user-id email user-data]
  (try
    (update-user! ctx user-id (assoc user-data :user/email [:db/unique email]))
    true
    (catch clojure.lang.ExceptionInfo e
      (if (= "Transaction violated a constraint" (ex-message e))
        false
        (throw e)))))

(defnp create-event!
  "Create a new calendar event."
  [ctx event-data]
  (create-entity! ctx {:entity-key :event
                       :data event-data}))

(defnp put-performance-report!
  "Replace the performance report document for one process instance.
   `report` carries the `:performance-report/*` fields; the document id is
   derived from the instance id so each instance keeps a single history."
  [ctx {:keys [instance-id instance-started-at]} report]
  (let [doc (merge {:xt/id          (keyword "performance-report" instance-id),
                    ::sm/type       :performance-report,
                    ::sm/created-at instance-started-at}
                   report)]
    (biff/submit-tx ctx [(assoc doc :db/doc-type :performance-report)])
    doc))

(defnp evict-entity!
  "Remove every version of a document from XTDB history.

   A soft delete or an overwrite keeps old versions readable through
   `entity-history`. Use this only where that history must not survive, such as
   an encrypted credential the user has disconnected or replaced."
  [ctx entity-id]
  (biff/submit-tx ctx [[::xt/evict entity-id]])
  entity-id)
