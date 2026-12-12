(ns tech.jgood.gleanmo.schema.meta)

(defn with-shared-meta
  "Add optional metadata to an entity schema. Leave registry aliases alone."
  [schema]
  (if (and (vector? schema) (= :map (first schema)))
    (conj schema [::ai-produced {:optional true, :hide true} :boolean])
    schema))

(def legacy-meta
  [[:tech.jgood.gleanmo.schema/created-at {:optional true} :instant]
   [:tech.jgood.gleanmo.schema/deleted-at {:optional true} :instant]
   [:tech.jgood.gleanmo.schema/type {:optional true} :keyword]])
