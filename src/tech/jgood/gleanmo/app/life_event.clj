(ns tech.jgood.gleanmo.app.life-event
  (:require
   [tech.jgood.gleanmo.crud.routes :as crud]
   [tech.jgood.gleanmo.schema      :refer [schema]]))

(def crud-routes
  (crud/gen-routes {:entity-key :life-event,
                    :entity-str "life-event",
                    :plural-str "life events",
                    :schema     schema}))
