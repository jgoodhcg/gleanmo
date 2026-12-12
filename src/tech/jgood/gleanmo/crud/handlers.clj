(ns tech.jgood.gleanmo.crud.handlers
  (:require [clojure.string :as str]
            [tech.jgood.gleanmo.app.shared :refer [get-user-time-zone local-path]]
            [tech.jgood.gleanmo.crud.forms.converters :refer [convert-field-value]]
            [tech.jgood.gleanmo.crud.forms :as forms]
            [tech.jgood.gleanmo.schema.meta :as sm]
            [tech.jgood.gleanmo.schema.utils :as schema-utils]
            [tech.jgood.gleanmo.db.mutations :as mutations]
            [tech.jgood.gleanmo.db.queries :as db]))

;; Helper function moved from forms.clj
(defn form->schema
  "Convert form params to schema-compatible data structure"
  [form-fields schema ctx]
  (let [fields (schema-utils/extract-schema-fields schema)]
    (-> form-fields
        (dissoc :__anti-forgery-token)
        (->> (reduce (fn [acc [k v]]
                       (let [k          (keyword k)
                             field-info (schema-utils/get-field-info schema k)]
                         ;; Identity, ownership, and creation provenance are
                         ;; set by the server.
                         (if (or (nil? field-info)
                                 (contains? #{:xt/id :user/id ::sm/ai-produced} k))
                           acc
                           (let [optional?  (get-in field-info [:opts :optional])
                                 #_{:clj-kondo/ignore [:shadowed-var]}
                                 type       (:type field-info)
                                 {:keys [input-type]}
                                 (schema-utils/input-type-info
                                  type (:opts field-info))]
                             ;; Skip empty values for optional fields, otherwise
                             ;; convert
                             (if (and optional? (or (nil? v) (and (string? v) (str/blank? v))))
                               acc ; Skip this field
                               (let [converted-value
                                     (try (convert-field-value input-type v ctx)
                                          (catch clojure.lang.ExceptionInfo e
                                            (if (:type (ex-data e))
                                              (throw (ex-info "Invalid form value"
                                                              {:crud/conversion-error true
                                                               :errors {k [(.getMessage e)]}} e))
                                              (throw e))))]
                                 (assoc acc k converted-value)))))))
                     ;; Start with defaults for missing boolean fields
                     (reduce (fn [acc field]
                               #_{:clj-kondo/ignore [:shadowed-var]}
                               (let [[field-key opts type] (if (map? (second field))
                                                             [(first field) (second field) (nth field 2)]
                                                             [(first field) {} (second field)])
                                     {:keys [input-type]} (schema-utils/determine-input-type type)
                                     optional? (:optional opts)]
                                 ;; Add default false value for boolean fields that aren't present in form data and aren't optional
                                 (if (and (= input-type :boolean)
                                          (not (contains? form-fields (name field-key)))
                                          (not optional?))
                                   (assoc acc field-key false)
                                   acc)))
                             {}
                             fields))))))

(defn default-label-from-field
  "If entity has a /label field in schema but no label value was provided,
   default it from a fallback field (e.g. :book/title -> :book/label)."
  [data entity-key label-fallbacks]
  (let [label-key (keyword (name entity-key) "label")]
    (if (and (contains? label-fallbacks entity-key)
             (not (contains? data label-key)))
      (let [fallback-key (get label-fallbacks entity-key)
            fallback-val (get data fallback-key)]
        (if fallback-val
          (assoc data label-key fallback-val)
          data))
      data)))

(def label-fallbacks
  "Map of entity-key -> fallback field to use when label is not provided."
  {:book :book/title})

(defn params->entity-data
  "Convert submitted form params into a schema-shaped, user-owned entity map.

   Shared by the full-form create handler and inline create (see
   `tech.jgood.gleanmo.crud.inline`) so both apply the same field conversion,
   label fallback, and ownership rules rather than drifting apart."
  [schema entity-key params user-id ctx]
  (-> params
      (dissoc :__anti-forgery-token :redirect "redirect")
      (form->schema schema ctx)
      (default-label-from-field entity-key label-fallbacks)
      (assoc :user/id user-id)))

(defn- create-entity-handler!
  "Handle entity creation from form submission"
  [{:keys [schema entity-key entity-str]}
   {:keys [session biff/db params headers], :as ctx}]
  (let [user-id        (:uid session)
        user           (db/get-entity-by-id db user-id)
        redirect-url   (or (get params "redirect") (get params :redirect))
        data-with-user (params->entity-data schema entity-key params
                                            (:xt/id user) ctx)
        ;; Check if time zone is being updated
        time-zone      (-> params
                           (get (str entity-str "/time-zone")))
        user-time-zone (get-user-time-zone ctx)
        new-tz         (and time-zone (not= user-time-zone time-zone))]

    ;; Use the mutations namespace to create the entity
    (mutations/create-entity!
     ctx
     {:entity-key entity-key,
      :data       data-with-user})

    ;; Optionally update user time zone
    (when new-tz
      (mutations/update-entity!
       ctx
       {:entity-key :user,
        :entity-id  user-id,
        :data       {:user/time-zone time-zone}}))

    ;; Return redirect response (use custom redirect if provided)
    (let [default-redirect (str "/app/crud/form/" entity-str "/new")
          final-redirect (local-path redirect-url default-redirect)
          is-htmx?       (some? (get headers "hx-request"))]
      (if is-htmx?
        {:status  200
         :headers {"HX-Redirect" final-redirect}}
        {:status  303,
         :headers {"location" final-redirect}}))))

(defn- submitted-param
  "[present? value] for a field's input name, tolerating string or keyword
   param keys."
  [params input-name]
  (cond
    (contains? params input-name)           [true (get params input-name)]
    (contains? params (keyword input-name)) [true (get params (keyword input-name))]
    :else                                   [false nil]))

(defn cleared-fields
  "`{field-key :db/dissoc}` for optional fields of a clearable input type
   that the form submitted blank while the stored entity still has a value.

   A field absent from the params was not on the form, so it is left alone;
   only an explicit blank clears, which keeps untouched fields intact on
   unrelated edits."
  [schema params current-entity]
  (into {}
        (for [entry (schema-utils/extract-schema-fields schema)
              :let  [{:keys [field-key opts type]} (schema-utils/parse-field entry)
                     {:keys [input-type]} (schema-utils/input-type-info type opts)
                     [present? v] (submitted-param
                                   params
                                   (schema-utils/ns-keyword->input-name field-key))]
              :when (and (:optional opts)
                         (or (:crud/clearable opts)
                             (contains? schema-utils/clearable-input-types input-type))
                         present?
                         (str/blank? (str v))
                         (contains? current-entity field-key))]
          [field-key :db/dissoc])))

(defn- update-entity-handler!
  "Handle entity update from form submission"
  [{:keys [schema entity-key entity-str]}
   {:keys [session params path-params biff/db headers] :as ctx}]
  (let [user-id        (:uid session)
        entity-id      (java.util.UUID/fromString (:id path-params))
        redirect-url   (or (get params "redirect") (get params :redirect))
        ;; Get current entity data to compare with
        current-entity (db/get-entity-for-user db entity-id user-id entity-key)]
    ;; The edit form posts back to its own URL, so a missing or foreign id
    ;; is treated as not found rather than written blind.
    (if (nil? current-entity)
      {:status 404
       :headers {"content-type" "text/plain"}
       :body "Not found."}
      (let [;; Process optional boolean fields that might have been unchecked
            updated-params (reduce (fn [acc field]
                                     #_{:clj-kondo/ignore [:shadowed-var]}
                                     (let [[field-key opts type] (if (map? (second field))
                                                                   [(first field) (second field) (nth field 2)]
                                                                   [(first field) {} (second field)])
                                           {:keys [input-type]} (schema-utils/determine-input-type type)
                                           field-name (schema-utils/ns-keyword->input-name field-key)
                                           optional? (:optional opts)]
                                       ;; For optional boolean fields that exist in current entity
                                       ;; but are missing from params (unchecked), explicitly set them to false
                                       (if (and (= input-type :boolean)
                                                optional?
                                                (not= ::sm/ai-produced field-key)
                                                (contains? current-entity field-key)
                                                (get current-entity field-key) ;; Currently true
                                                (not (contains? params field-name)))
                                         (assoc acc field-name "false") ;; Explicitly set to false
                                         acc)))
                                   params
                                   (schema-utils/extract-schema-fields schema))

            form-data      (-> (form->schema updated-params schema ctx)
                               (default-label-from-field entity-key label-fallbacks)
                               (merge (cleared-fields schema params current-entity)))
            time-zone      (-> params
                               (get (str entity-str "/time-zone")))
            user-time-zone (get-user-time-zone ctx)
            new-tz         (and time-zone (not= user-time-zone time-zone))]

        ;; Update the entity
        (mutations/update-entity!
         ctx
         {:entity-key entity-key,
          :entity-id  entity-id,
          :data       form-data})

        ;; Optionally update user time zone
        (when new-tz
          (mutations/update-entity!
           ctx
           {:entity-key :user,
            :entity-id  user-id,
            :data       {:user/time-zone time-zone}}))

        ;; Return redirect response
        (let [default-redirect (str "/app/crud/form/" entity-str "/edit/" entity-id)
              final-redirect   (local-path redirect-url default-redirect)
              is-htmx?         (some? (get headers "hx-request"))]
          (if is-htmx?
            {:status  200
             :headers {"HX-Redirect" final-redirect}}
            {:status  303,
             :headers {"location" final-redirect}}))))))

(defn- with-form-errors
  "Render submitted values for recognized conversion and write-validation errors."
  [handler render-form config ctx]
  (try
    (handler config ctx)
    (catch clojure.lang.ExceptionInfo e
      (if (or (mutations/invalid-write? e) (:crud/conversion-error (ex-data e)))
        (render-form config (assoc ctx :crud/errors (:errors (ex-data e))
                                   :crud/submitted (:params ctx)))
        (throw e)))))

(defn create-entity!
  "Create an entity, or render the submitted form with field validation errors."
  [config ctx]
  (with-form-errors create-entity-handler! forms/new-form config ctx))

(defn update-entity!
  "Update an entity, or render the submitted form with field validation errors."
  [config ctx]
  (with-form-errors update-entity-handler! forms/edit-form config ctx))

(defn delete-entity!
  "Soft-delete an entity by setting its deleted-at timestamp"
  [{:keys [entity-key entity-str]} {:keys [biff/db path-params], :as ctx}]
  (let [entity-id (java.util.UUID/fromString (:id path-params))
        user-id   (-> ctx
                      :session
                      :uid)
        entity    (db/get-entity-for-user db
                                          entity-id
                                          user-id
                                          entity-key)]
    ;; Perform soft delete by setting deleted-at timestamp if entity exists
    (if entity
      (do
        ;; Use the mutations namespace to delete the entity
        (mutations/soft-delete-entity!
         ctx
         {:entity-key entity-key,
          :entity-id  entity-id})

        {:status  303,
         :headers {"location" (str "/app/crud/" entity-str)}})
      ;; Entity not found or doesn't belong to this user
      {:status  303,
       :headers {"location" (str "/app/crud/" entity-str)}})))
