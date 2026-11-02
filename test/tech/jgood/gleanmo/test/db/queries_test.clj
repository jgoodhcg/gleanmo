(ns tech.jgood.gleanmo.test.db.queries-test
  (:require
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [clojure.tools.logging :as log]
   [com.biffweb :as biff
    :refer [test-xtdb-node]]
   [spy.core :as spy]
   [tech.jgood.gleanmo :as main]
   [tech.jgood.gleanmo.db.mutations :as mutations]
   [tech.jgood.gleanmo.db.queries :as queries]
   [tech.jgood.gleanmo.schema :as schema-registry]
   [tech.jgood.gleanmo.schema.meta :as sm]
   [tick.core :as t]
   [xtdb.api :as xt])
  (:import
   [java.time LocalDate]
   [java.util UUID]))

(defn get-context
  [node]
  {:biff.xtdb/node node,
   :biff/db (xt/db node),
   :biff/malli-opts #'main/malli-opts})

(defn create-valid-cruddy-data
  "Creates a valid cruddy entity for the specified user-id or a random one if not provided"
  ([]
   (create-valid-cruddy-data (UUID/randomUUID)))
  ([user-id]
   (let [now (t/now)
         habit-id (UUID/randomUUID)
         location-id (UUID/randomUUID)]
     {:user/id user-id,
      :cruddy/label "Test Cruddy",
      :cruddy/notes "Some notes for testing",
      :cruddy/num 42.5,
      :cruddy/bool true,
      :cruddy/integer 10,
      :cruddy/single-relation habit-id,
      :cruddy/another-single-relation location-id,
      :cruddy/set-relation #{habit-id},
      :cruddy/enum :a,
      :cruddy/time-zone "UTC",
      :cruddy/timestamp now})))

(deftest get-entity-by-attribute-for-user-test
  (testing "the lookup is constrained by user, type, attribute, and value"
    (with-open [node (test-xtdb-node [])]
      (let [ctx           (get-context node)
            user-id       (UUID/randomUUID)
            other-user-id (UUID/randomUUID)
            expected-id   (mutations/create-entity!
                           ctx
                           {:entity-key :habit
                            :data {:user/id user-id
                                   :habit/label "Timeline habit"}})]
        (mutations/create-entity!
         ctx
         {:entity-key :habit
          :data {:user/id other-user-id
                 :habit/label "Timeline habit"}})
        (let [entity (queries/get-entity-by-attribute-for-user
                      (xt/db node)
                      user-id
                      :habit
                      :habit/label
                      "Timeline habit")]
          (is (= expected-id (:xt/id entity))))))))

;; Create test entities with various attributes to test filtering
(defn create-test-entities
  [ctx user-id]
  (let [sensitive-entity-id (mutations/create-entity!
                             ctx
                             {:entity-key :cruddy,
                              :data (merge
                                     (create-valid-cruddy-data user-id)
                                     {:cruddy/label "Sensitive Entity",
                                      :cruddy/sensitive true})})

        archived-entity-id (mutations/create-entity!
                            ctx
                            {:entity-key :cruddy,
                             :data (merge
                                    (create-valid-cruddy-data user-id)
                                    {:cruddy/label "Archived Entity",
                                     :cruddy/archived true})})

        normal-entity-id (mutations/create-entity!
                          ctx
                          {:entity-key :cruddy,
                           :data (merge
                                  (create-valid-cruddy-data user-id)
                                  {:cruddy/label "Normal Entity"})})

        ;; Return the created IDs for reference in tests
        entity-ids {:sensitive sensitive-entity-id,
                    :archived archived-entity-id,
                    :normal normal-entity-id}]

    entity-ids))

(defn create-related-entities
  [ctx user-id]
  (let [habit-id (mutations/create-entity!
                  ctx
                  {:entity-key :habit,
                   :data {:user/id user-id,
                          :habit/label "Test Habit",
                          :habit/notes "Habit notes",
                          :habit/sensitive false}})

        habit-sensitive-id (mutations/create-entity!
                            ctx
                            {:entity-key :habit,
                             :data {:user/id user-id,
                                    :habit/label "Sensitive Habit",
                                    :habit/notes "Sensitive habit notes",
                                    :habit/sensitive true}})

        location-id (mutations/create-entity!
                     ctx
                     {:entity-key :location,
                      :data {:user/id user-id,
                             :location/label "Test Location",
                             :location/notes "Location notes",
                             :location/archived false}})

        location-archived-id
        (mutations/create-entity!
         ctx
         {:entity-key :location,
          :data {:user/id user-id,
                 :location/label "Archived Location",
                 :location/notes "Archived location notes",
                 :location/archived true}})

        entity-with-normal-relations-id
        (mutations/create-entity!
         ctx
         {:entity-key :cruddy,
          :data (merge (create-valid-cruddy-data user-id)
                       {:cruddy/label "Entity with normal relations",
                        :cruddy/single-relation habit-id,
                        :cruddy/another-single-relation location-id,
                        :cruddy/set-relation #{habit-id}})})

        entity-with-sensitive-relation-id
        (mutations/create-entity!
         ctx
         {:entity-key :cruddy,
          :data (merge (create-valid-cruddy-data user-id)
                       {:cruddy/label "Entity with sensitive relation",
                        :cruddy/single-relation habit-sensitive-id,
                        :cruddy/another-single-relation location-id,
                        :cruddy/set-relation #{habit-id}})})

        entity-with-archived-relation-id
        (mutations/create-entity!
         ctx
         {:entity-key :cruddy,
          :data (merge (create-valid-cruddy-data user-id)
                       {:cruddy/label "Entity with archived relation",
                        :cruddy/single-relation habit-id,
                        :cruddy/another-single-relation
                        location-archived-id,
                        :cruddy/set-relation #{habit-id}})})

        ;; Return all the entity IDs for tests
        entity-ids {:habit habit-id,
                    :habit-sensitive habit-sensitive-id,
                    :location location-id,
                    :location-archived location-archived-id,
                    :normal-relations entity-with-normal-relations-id,
                    :sensitive-relation entity-with-sensitive-relation-id,
                    :archived-relation entity-with-archived-relation-id}]

    entity-ids))

(deftest get-entity-by-id-test
  (testing "get-entity-by-id"
    (with-open [node (test-xtdb-node [])]
      (let [ctx (get-context node)
            user-id (UUID/randomUUID)
            entity-data (create-valid-cruddy-data user-id)
            entity-id (mutations/create-entity! ctx
                                                {:entity-key :cruddy,
                                                 :data entity-data})
            db (xt/db node)]

        (testing "should return entity when it exists"
          (let [entity (queries/get-entity-by-id db entity-id)]
            (is (some? entity))
            (is (= entity-id (:xt/id entity)))
            (is (= (:cruddy/label entity-data) (:cruddy/label entity)))))

        (testing "should return nil for non-existent entity"
          (let [random-id (UUID/randomUUID)
                entity (queries/get-entity-by-id db random-id)]
            (is (nil? entity))))))))

(deftest get-entity-for-user-test
  (testing "get-entity-for-user"
    (with-open [node (test-xtdb-node [])]
      (let [ctx (get-context node)
            user-id (UUID/randomUUID)
            other-user-id (UUID/randomUUID)
            entity-data (create-valid-cruddy-data user-id)
            entity-id (mutations/create-entity! ctx
                                                {:entity-key :cruddy,
                                                 :data entity-data})
            db (xt/db node)]

        (testing "should return entity when it belongs to the user"
          (let [entity
                (queries/get-entity-for-user db entity-id user-id :cruddy)]
            (is (some? entity))
            (is (= entity-id (:xt/id entity)))
            (is (= user-id (:user/id entity)))))

        (testing "should return nil for entity that doesn't belong to the user"
          (let [entity (queries/get-entity-for-user db
                                                    entity-id
                                                    other-user-id
                                                    :cruddy)]
            (is (nil? entity))))

        (testing "should return nil for entity of incorrect type"
          (let [entity (queries/get-entity-for-user db
                                                    entity-id
                                                    user-id
                                                    :wrong-type)]
            (is (nil? entity))))))))

(deftest all-entities-for-user-test
  (testing "all-entities-for-user"
    (with-open [node (test-xtdb-node [])]
      (let [ctx (get-context node)
            user-id (UUID/randomUUID)
            other-user-id (UUID/randomUUID)
            entity-ids (create-test-entities ctx user-id)
            ;; Create an entity for a different user to test filtering by
            ;; user
            _ (mutations/create-entity!
               ctx
               {:entity-key :cruddy,
                :data (merge (create-valid-cruddy-data other-user-id)
                             {:cruddy/label "Other User's Entity"})})
            db (xt/db node)]

        (testing
         "should return all non-sensitive, non-archived entities by default"
          (let [entities (queries/all-entities-for-user db user-id :cruddy)]
            (is (= 1 (count entities)))
            (is (= (:normal entity-ids) (:xt/id (first entities))))))

        (testing
         "should include sensitive entities when filter-sensitive is true"
          (let [entities (queries/all-entities-for-user
                          db
                          user-id
                          :cruddy
                          :filter-sensitive
                          true)]
            (is (= 2 (count entities)))
            (is (some #(= (:normal entity-ids) (:xt/id %)) entities))
            (is (some #(= (:sensitive entity-ids) (:xt/id %)) entities))))

        (testing "should include archived entities when filter-archived is true"
          (let [entities (queries/all-entities-for-user
                          db
                          user-id
                          :cruddy
                          :filter-archived
                          true)]
            (is (= 2 (count entities)))
            (is (some #(= (:normal entity-ids) (:xt/id %)) entities))
            (is (some #(= (:archived entity-ids) (:xt/id %)) entities))))

        (testing "should include all entity types when both filters are true"
          (let [entities (queries/all-entities-for-user
                          db
                          user-id
                          :cruddy
                          :filter-sensitive true
                          :filter-archived true)]
            (is (= 3 (count entities)))
            (is (some #(= (:normal entity-ids) (:xt/id %)) entities))
            (is (some #(= (:sensitive entity-ids) (:xt/id %)) entities))
            (is (some #(= (:archived entity-ids) (:xt/id %)) entities))))

        (testing "should not return entities for other users"
          (let [entities (queries/all-entities-for-user
                          db
                          user-id
                          :cruddy
                          :filter-sensitive true
                          :filter-archived true)]
            (is (every? #(= user-id (:user/id %)) entities))))))))

(deftest entities-with-related-filtering-test
  (testing "all-entities-for-user with relationship filtering"
    (with-open [node (test-xtdb-node [])]
      (let [ctx (get-context node)
            user-id (UUID/randomUUID)
            related-entity-ids (create-related-entities ctx user-id)
            db (xt/db node)
            ;; Mock the relationship fields structure expected by the
            ;; function
            relationship-fields [{:field-key :cruddy/single-relation,
                                  :input-type :single-relationship,
                                  :related-entity-str "habit"}
                                 {:field-key :cruddy/another-single-relation,
                                  :input-type :single-relationship,
                                  :related-entity-str "location"}
                                 {:field-key :cruddy/set-relation,
                                  :input-type :many-relationship,
                                  :related-entity-str "habit"}]]

        (testing
         "should filter out entities with sensitive related entities when filter-sensitive is false"
          (let [entities (queries/all-entities-for-user
                          db
                          user-id
                          :cruddy
                          :filter-sensitive false
                          :filter-references true
                          :relationship-fields relationship-fields)]
            ;; Should only include normal entities without sensitive
            ;; relations
            (is (some #(= (:normal-relations related-entity-ids) (:xt/id %))
                      entities))
            (is (not-any? #(= (:sensitive-relation related-entity-ids)
                              (:xt/id %))
                          entities))))

        (testing
         "should filter out entities with archived related entities when filter-archived is false"
          (let [entities (queries/all-entities-for-user
                          db
                          user-id
                          :cruddy
                          :filter-archived false
                          :filter-references true
                          :relationship-fields relationship-fields)]
            ;; Should only include normal entities without archived
            ;; relations
            (is (some #(= (:normal-relations related-entity-ids) (:xt/id %))
                      entities))
            (is (not-any? #(= (:archived-relation related-entity-ids)
                              (:xt/id %))
                          entities))))

        (testing "should include all entities when both filters are true"
          (let [entities (queries/all-entities-for-user
                          db
                          user-id
                          :cruddy
                          :filter-sensitive true
                          :filter-archived true
                          :filter-references true
                          :relationship-fields relationship-fields)]
            ;; Should include all types of entities
            (is (some #(= (:normal-relations related-entity-ids) (:xt/id %))
                      entities))
            (is (some #(= (:sensitive-relation related-entity-ids) (:xt/id %))
                      entities))
            (is (some #(= (:archived-relation related-entity-ids) (:xt/id %))
                      entities))))))))

(deftest pagination-respects-filtering-test
  (testing "should backfill filtered rows to satisfy limit"
    (with-open [node (test-xtdb-node [])]
      (let [ctx (get-context node)
            user-id (UUID/randomUUID)]
        ;; Insert enough sensitive entities to exceed the initial batch size
        (doseq [i (range 40)]
          (mutations/create-entity!
           ctx
           {:entity-key :cruddy,
            :data (merge (create-valid-cruddy-data user-id)
                         {:cruddy/label (format "A-sensitive-%02d" i),
                          :cruddy/sensitive true})}))

        ;; Insert normal entities that should populate the final page
        (doseq [i (range 5)]
          (mutations/create-entity!
           ctx
           {:entity-key :cruddy,
            :data (merge (create-valid-cruddy-data user-id)
                         {:cruddy/label (format "Z-normal-%02d" i)})}))

        (let [db (xt/db node)
              entities (queries/all-entities-for-user
                        db
                        user-id
                        :cruddy
                        :filter-sensitive false
                        :order-key :cruddy/label
                        :order-direction :asc
                        :limit 5)
              labels (map :cruddy/label entities)
              expected (set (map #(format "Z-normal-%02d" %) (range 5)))]
          (is (= 5 (count entities)))
          (is (not-any? :cruddy/sensitive entities))
          (is (= expected (set labels))))))))

(deftest heatmap-queries-filter-and-reconstruct-rows-test
  (testing "heatmap queries use visible year/range data without full docs"
    (with-open [node (test-xtdb-node [])]
      (let [ctx (get-context node)
            user-id (UUID/randomUUID)
            other-user-id (UUID/randomUUID)
            normal-habit-id (mutations/create-entity!
                             ctx
                             {:entity-key :habit,
                              :data {:user/id user-id,
                                     :habit/label "Visible Habit"}})
            normal-habit-2-id (mutations/create-entity!
                               ctx
                               {:entity-key :habit,
                                :data {:user/id user-id,
                                       :habit/label "Visible Habit 2"}})
            sensitive-habit-id (mutations/create-entity!
                                ctx
                                {:entity-key :habit,
                                 :data {:user/id user-id,
                                        :habit/label "Sensitive Habit",
                                        :habit/sensitive true}})
            location-id (mutations/create-entity!
                         ctx
                         {:entity-key :location,
                          :data {:user/id user-id,
                                 :location/label "Visible Location"}})
            mk-cruddy! (fn [label timestamp extra]
                         (mutations/create-entity!
                          ctx
                          {:entity-key :cruddy,
                           :data (merge
                                  (create-valid-cruddy-data user-id)
                                  {:cruddy/label label,
                                   :cruddy/timestamp (t/instant timestamp),
                                   :cruddy/single-relation normal-habit-id,
                                   :cruddy/another-single-relation location-id,
                                   :cruddy/set-relation #{normal-habit-id}}
                                  extra)}))
            visible-2025-id (mk-cruddy! "Visible 2025"
                                        "2025-06-01T12:00:00Z"
                                        {})
            visible-2026-id (mk-cruddy! "Visible 2026"
                                        "2026-01-02T12:00:00Z"
                                        {:cruddy/set-relation #{normal-habit-id
                                                                normal-habit-2-id}})
            sensitive-id (mk-cruddy! "Sensitive row"
                                     "2026-02-01T12:00:00Z"
                                     {:cruddy/sensitive true})
            archived-id (mk-cruddy! "Archived row"
                                    "2024-02-01T12:00:00Z"
                                    {:cruddy/archived true})
            sensitive-relation-id (mk-cruddy! "Sensitive relation"
                                              "2026-03-01T12:00:00Z"
                                              {:cruddy/single-relation
                                               sensitive-habit-id})
            _ (mutations/create-entity!
               ctx
               {:entity-key :cruddy,
                :data (merge (create-valid-cruddy-data other-user-id)
                             {:cruddy/label "Other user",
                              :cruddy/timestamp
                              (t/instant "2026-04-01T12:00:00Z")})})
            db (xt/db node)
            cruddy-schema (:cruddy schema-registry/schema)
            hidden-settings {:show-sensitive false, :show-archived false}
            visible-settings {:show-sensitive true, :show-archived true}]
        (testing "years include only visible distinct entity counts"
          (is (= [{:year 2026, :count 1}
                  {:year 2025, :count 1}]
                 (queries/years-with-data-for-user
                  db
                  user-id
                  :cruddy
                  cruddy-schema
                  :user-settings hidden-settings))))

        (testing "year data is bounded and reconstructs relationship tuples"
          (let [rows (queries/heatmap-data-for-user
                      db
                      user-id
                      :cruddy
                      cruddy-schema
                      (t/instant "2026-01-01T00:00:00Z")
                      (t/instant "2026-12-31T23:59:59Z")
                      :user-settings hidden-settings)]
            (is (= [visible-2026-id] (mapv :xt/id rows)))
            (is (= (t/instant "2026-01-02T12:00:00Z")
                   (:cruddy/timestamp (first rows))))
            (is (= #{normal-habit-id normal-habit-2-id}
                   (:cruddy/set-relation (first rows))))
            (is (= normal-habit-id (:cruddy/single-relation (first rows))))))

        (testing "settings can include direct and related flagged rows"
          (let [rows (queries/heatmap-data-for-user
                      db
                      user-id
                      :cruddy
                      cruddy-schema
                      (t/instant "2024-01-01T00:00:00Z")
                      (t/instant "2026-12-31T23:59:59Z")
                      :user-settings visible-settings)
                ids (set (map :xt/id rows))]
            (is (contains? ids visible-2025-id))
            (is (contains? ids visible-2026-id))
            (is (contains? ids sensitive-id))
            (is (contains? ids archived-id))
            (is (contains? ids sensitive-relation-id))))))))

(deftest all-for-user-query-test
  (testing "all-for-user-query"
    (with-open [node (test-xtdb-node [])]
      (let [ctx (get-context node)
            user-id (UUID/randomUUID)
            entity-ids (create-test-entities ctx user-id)
            db (xt/db node)
            ;; Create a schema map similar to what would be used in the
            ;; application
            mock-schema [:map {:closed true}
                         [:cruddy/single-relation :habit/id]
                         [:cruddy/another-single-relation :location/id]
                         [:cruddy/set-relation [:set :habit/id]]]
            ;; Create a mock request context
            request-ctx {:biff/db db,
                         :session {:uid user-id},
                         :params {}}]

        (testing "should filter entities based on params"
          (let [result (queries/all-for-user-query
                        {:entity-type-str "cruddy",
                         :schema mock-schema,
                         :filter-references true}
                        request-ctx)]
            ;; By default, should only include non-sensitive, non-archived
            ;; entities
            (is (= 1 (count result)))
            (is (= (:normal entity-ids) (:xt/id (first result))))))

        (testing "should respect user sensitive setting"
          ;; Create user first, then update to show sensitive entities  
          (let [_ (mutations/create-entity!
                   ctx
                   {:entity-key :user,
                    :data {:user/email "test@example.com"
                           :user/joined-at (t/now)
                           :xt/id user-id}})
                _ (mutations/update-user!
                   ctx
                   user-id
                   {:user/show-sensitive true})
                ;; Refresh the db reference to see the new settings
                updated-db (xt/db node)
                updated-ctx (assoc request-ctx :biff/db updated-db)
                result (queries/all-for-user-query
                        {:entity-type-str "cruddy",
                         :schema mock-schema,
                         :filter-references true}
                        updated-ctx)]
            ;; Should include sensitive entities
            (is (= 2 (count result)))
            (is (some #(= (:sensitive entity-ids) (:xt/id %)) result))
            (is (some #(= (:normal entity-ids) (:xt/id %)) result))))

        (testing "should respect user archived setting"
          ;; Create a fresh user and set archived setting
          (let [archived-user-id (UUID/randomUUID)
                _ (mutations/create-entity!
                   ctx
                   {:entity-key :user,
                    :data {:user/email "test-archived@example.com"
                           :user/joined-at (t/now)
                           :user/show-archived true
                           :xt/id archived-user-id}})
                ;; Create test entities for this user
                archived-entity-ids (create-test-entities ctx archived-user-id)
                ;; Refresh the db reference and create new request context for this user
                updated-db (xt/db node)
                archived-ctx {:biff/db db,
                              :session {:uid archived-user-id},
                              :params {}}
                result (queries/all-for-user-query
                        {:entity-type-str "cruddy",
                         :schema mock-schema,
                         :filter-references true}
                        (assoc archived-ctx :biff/db updated-db))]
            ;; Should include archived entities
            (is (= 2 (count result)))
            (is (some #(= (:archived archived-entity-ids) (:xt/id %)) result))
            (is (some #(= (:normal archived-entity-ids) (:xt/id %)) result))))))))

(deftest all-for-user-query-user-settings-integration-test
  (testing "all-for-user-query integration with user settings"
    (with-open [node (test-xtdb-node [])]
      (let [ctx (get-context node)
            user-id (UUID/randomUUID)
            entity-ids (create-test-entities ctx user-id)
            mock-schema [:map {:closed true}
                         [:cruddy/single-relation :habit/id]
                         [:cruddy/another-single-relation :location/id]
                         [:cruddy/set-relation [:set :habit/id]]]]

        (testing "should default to hiding sensitive and archived when user has no settings"
          ;; Create user without any settings fields
          (let [_ (mutations/create-entity!
                   ctx
                   {:entity-key :user,
                    :data {:user/email "test@example.com"
                           :user/joined-at (t/now)
                           :xt/id user-id}})
                updated-db (xt/db node)
                request-ctx {:biff/db updated-db,
                             :session {:uid user-id},
                             :params {}}
                result (queries/all-for-user-query
                        {:entity-type-str "cruddy",
                         :schema mock-schema,
                         :filter-references true}
                        request-ctx)]

            ;; Should only show normal entity (hide sensitive and archived)
            (is (= 1 (count result)))
            (is (= (:normal entity-ids) (:xt/id (first result))))))

        (testing "should show sensitive entities when user setting is true"
          (let [_ (mutations/update-user!
                   ctx
                   user-id
                   {:user/show-sensitive true})
                updated-db (xt/db node)
                request-ctx {:biff/db updated-db,
                             :session {:uid user-id},
                             :params {}}
                result (queries/all-for-user-query
                        {:entity-type-str "cruddy",
                         :schema mock-schema,
                         :filter-references true}
                        request-ctx)]

            ;; Should show normal + sensitive (still hide archived)
            (is (= 2 (count result)))
            (is (some #(= (:normal entity-ids) (:xt/id %)) result))
            (is (some #(= (:sensitive entity-ids) (:xt/id %)) result))))

        (testing "should show archived entities when user setting is true"
          (let [_ (mutations/update-user!
                   ctx
                   user-id
                   {:user/show-sensitive false ; Turn off sensitive
                    :user/show-archived true}) ; Turn on archived
                updated-db (xt/db node)
                request-ctx {:biff/db updated-db,
                             :session {:uid user-id},
                             :params {}}
                result (queries/all-for-user-query
                        {:entity-type-str "cruddy",
                         :schema mock-schema,
                         :filter-references true}
                        request-ctx)]

            ;; Should show normal + archived (hide sensitive)
            (is (= 2 (count result)))
            (is (some #(= (:normal entity-ids) (:xt/id %)) result))
            (is (some #(= (:archived entity-ids) (:xt/id %)) result))))

        (testing "should show all entities when both settings are true"
          (let [_ (mutations/update-user!
                   ctx
                   user-id
                   {:user/show-sensitive true
                    :user/show-archived true})
                updated-db (xt/db node)
                request-ctx {:biff/db updated-db,
                             :session {:uid user-id},
                             :params {}}
                result (queries/all-for-user-query
                        {:entity-type-str "cruddy",
                         :schema mock-schema,
                         :filter-references true}
                        request-ctx)]

           ;; Should show all entities
            (is (= 3 (count result)))
            (is (some #(= (:normal entity-ids) (:xt/id %)) result))
            (is (some #(= (:sensitive entity-ids) (:xt/id %)) result))
            (is (some #(= (:archived entity-ids) (:xt/id %)) result))))

        (testing "supports limit and offset pagination"
          (let [_ (mutations/update-user!
                   ctx
                   user-id
                   {:user/show-sensitive true
                    :user/show-archived true})
                updated-db (xt/db node)
                request-ctx {:biff/db updated-db
                             :session {:uid user-id}
                             :params {}}
                first-page (queries/all-for-user-query
                            {:entity-type-str "cruddy"
                             :schema mock-schema
                             :filter-references false
                             :limit 1
                             :offset 0
                             :order-direction :desc}
                            request-ctx)
                second-page (queries/all-for-user-query
                             {:entity-type-str "cruddy"
                              :schema mock-schema
                              :filter-references false
                              :limit 1
                              :offset 1
                              :order-direction :desc}
                             request-ctx)]
            (is (= 1 (count first-page)))
            (is (= 1 (count second-page)))
            (is (not= (:xt/id (first first-page))
                      (:xt/id (first second-page))))))

        (testing "should ignore query parameters (params no longer control filtering)"
          (let [_ (mutations/update-user!
                   ctx
                   user-id
                   {:user/show-sensitive false
                    :user/show-archived false})
                updated-db (xt/db node)
                ;; Try to override with params (should be ignored)
                request-ctx {:biff/db updated-db,
                             :session {:uid user-id},
                             :params {:sensitive "true" ; These should be ignored
                                      :archived "true"}}
                result (queries/all-for-user-query
                        {:entity-type-str "cruddy",
                         :schema mock-schema,
                         :filter-references true}
                        request-ctx)]

            ;; Should still only show normal entity (params ignored)
            (is (= 1 (count result)))
            (is (= (:normal entity-ids) (:xt/id (first result))))))

        (testing "should handle user with missing settings gracefully"
          (let [missing-user-id (UUID/randomUUID)
                _ (create-test-entities ctx missing-user-id)
                _ (mutations/create-entity!
                   ctx
                   {:entity-key :user,
                    :data {:user/email "missing-test@example.com"
                           :user/joined-at (t/now)
                           :xt/id missing-user-id}})
                updated-db (xt/db node)
                request-ctx {:biff/db updated-db,
                             :session {:uid missing-user-id},
                             :params {}}
                result (queries/all-for-user-query
                        {:entity-type-str "cruddy",
                         :schema mock-schema,
                         :filter-references true}
                        request-ctx)]

            ;; Missing fields should be treated as false (show only normal)
            (is (= 1 (count result)))))))))

(deftest get-user-settings-test
  (testing "get-user-settings function - consolidated user settings query"
    (with-open [node (test-xtdb-node [])]
      (let [ctx (get-context node)
            db (xt/db node)]

        (testing "should return nil when user-id is nil"
          (let [result (queries/get-user-settings db nil)]
            (is (nil? result))))

        (testing "should return default values when user doesn't exist"
          (let [non-existent-user-id (UUID/randomUUID)
                result (queries/get-user-settings db non-existent-user-id)]
            (is (= {:email nil
                    :show-sensitive false
                    :show-archived false
                    :show-bm-logs true} result))))

        (testing "should return all user settings when user exists with all fields"
          (let [user-id (UUID/randomUUID)
                _ (mutations/create-entity!
                   ctx
                   {:entity-key :user,
                    :data {:user/email "complete@example.com"
                           :user/joined-at (t/now)
                           :user/show-sensitive true
                           :user/show-archived false
                           :xt/id user-id}})
                updated-db (xt/db node)
                result (queries/get-user-settings updated-db user-id)]
            (is (= {:email "complete@example.com"
                    :show-sensitive true
                    :show-archived false
                    :show-bm-logs true} result))))

        (testing "should return false for missing optional boolean fields"
          (let [user-id (UUID/randomUUID)
                _ (mutations/create-entity!
                   ctx
                   {:entity-key :user,
                    :data {:user/email "minimal@example.com"
                           :user/joined-at (t/now)
                           :xt/id user-id}})
                updated-db (xt/db node)
                result (queries/get-user-settings updated-db user-id)]
            (is (= {:email "minimal@example.com"
                    :show-sensitive false
                    :show-archived false
                    :show-bm-logs true} result))))

        (testing "should handle mixed true/false boolean values"
          (let [user-id (UUID/randomUUID)
                _ (mutations/create-entity!
                   ctx
                   {:entity-key :user,
                    :data {:user/email "mixed@example.com"
                           :user/joined-at (t/now)
                           :user/show-sensitive false
                           :user/show-archived true
                           :xt/id user-id}})
                updated-db (xt/db node)
                result (queries/get-user-settings updated-db user-id)]
            (is (= {:email "mixed@example.com"
                    :show-sensitive false
                    :show-archived true
                    :show-bm-logs true} result))))))))

(deftest query-count-with-relationship-filtering-test
  (testing "query count when filtering by related entity attributes"
    (with-open [node (test-xtdb-node [])]
      (let [ctx (get-context node)
            user-id (UUID/randomUUID)
            _ (dotimes [_ 5]
                (create-related-entities ctx user-id))
            db (xt/db node)
            relationship-fields [{:field-key :cruddy/single-relation
                                  :input-type :single-relationship
                                  :related-entity-str "habit"}
                                 {:field-key :cruddy/another-single-relation
                                  :input-type :single-relationship
                                  :related-entity-str "location"}
                                 {:field-key :cruddy/set-relation
                                  :input-type :many-relationship
                                  :related-entity-str "habit"}]]
        (testing "uses batched queries for related entity lookups"
          ;; With batching: O(1) network round-trips (1 main + 1 batch query)
          ;; Without batching: O(N*M*K) round-trips where N=entities, M=fields, K=IDs
          ;; Data processing is still O(n), but network latency dominates
          (with-redefs [biff/q (spy/spy biff/q)]
            (let [entities (queries/all-entities-for-user
                            db
                            user-id
                            :cruddy
                            :filter-sensitive false
                            :filter-archived false
                            :filter-references true
                            :relationship-fields relationship-fields)
                  query-count (spy/call-count biff/q)]
              (is (pos? (count entities)) "Should return some entities")
              (is (<= query-count 5)
                  (format "Expected batched queries (<= 5), got %d" query-count)))))))))

(deftest tasks-for-today-excludes-canceled-test
  (testing "tasks-for-today excludes terminal states and keeps actionable focused tasks"
    (with-open [node (test-xtdb-node [])]
      (let [ctx      (get-context node)
            user-id  (UUID/randomUUID)
            today    (LocalDate/now)
            yesterday (.minusDays today 1)
            _        (mutations/create-entity!
                      ctx
                      {:entity-key :task
                       :data {:user/id user-id
                              :task/label "Now Today"
                              :task/state :now
                              :task/focus-date today}})
            _        (mutations/create-entity!
                      ctx
                      {:entity-key :task
                       :data {:user/id user-id
                              :task/label "Done Today"
                              :task/state :done
                              :task/focus-date today}})
            _        (mutations/create-entity!
                      ctx
                      {:entity-key :task
                       :data {:user/id user-id
                              :task/label "Canceled Carryover"
                              :task/state :canceled
                              :task/focus-date yesterday}})
            _        (mutations/create-entity!
                      ctx
                      {:entity-key :task
                       :data {:user/id user-id
                              :task/label "Now Carryover"
                              :task/state :now
                              :task/focus-date yesterday}})
            tasks    (queries/tasks-for-today (xt/db node) user-id today)
            labels   (set (map :task/label tasks))]
        (is (= #{"Now Today" "Now Carryover"} labels))
        (is (not (contains? labels "Done Today")))
        (is (not (contains? labels "Canceled Carryover")))))))

(deftest sets-for-sessions-test
  (testing "sets-for-sessions stays within the requested sessions and user"
    (with-open [node (test-xtdb-node [])]
      (let [ctx           (get-context node)
            user-id       (UUID/randomUUID)
            other-user-id (UUID/randomUUID)
            session-a     (UUID/randomUUID)
            session-b     (UUID/randomUUID)
            ignored       (UUID/randomUUID)
            beginning-a   (t/instant "2026-07-29T12:00:00Z")
            beginning-b   (t/instant "2026-07-29T13:00:00Z")
            set-a         (mutations/create-entity!
                           ctx
                           {:entity-key :exercise-set
                            :data {:user/id user-id
                                   :exercise-set/session-id session-a
                                   :exercise-set/beginning beginning-a}})
            set-b         (mutations/create-entity!
                           ctx
                           {:entity-key :exercise-set
                            :data {:user/id user-id
                                   :exercise-set/session-id session-b
                                   :exercise-set/beginning beginning-b}})]
        (mutations/create-entity!
         ctx
         {:entity-key :exercise-set
          :data {:user/id user-id
                 :exercise-set/session-id ignored
                 :exercise-set/beginning beginning-a}})
        (mutations/create-entity!
         ctx
         {:entity-key :exercise-set
          :data {:user/id other-user-id
                 :exercise-set/session-id session-a
                 :exercise-set/beginning beginning-a}})
        (is (= [set-a set-b]
               (mapv :xt/id
                     (queries/sets-for-sessions
                      (xt/db node) user-id [session-a session-b]))))
        (is (= [] (queries/sets-for-sessions
                   (xt/db node) user-id [])))))))

;; Workout screen reads. Seeded as raw documents so timestamps are exact.

(defn- workout-doc
  [user-id entity-type created attrs]
  (merge {:xt/id (UUID/randomUUID) :user/id user-id ::sm/type entity-type
          ::sm/created-at created}
         attrs))

(deftest lines-for-sets-test
  (testing "parent-driven, but still owner-scoped and deletion-aware"
    (let [user-id (UUID/randomUUID)
          other   (UUID/randomUUID)
          set-a   (UUID/randomUUID)
          set-b   (UUID/randomUUID)
          at      #(t/instant (str "2026-07-29T12:00:0" % "Z"))
          line    (fn [uid set-id n & [extra]]
                    (workout-doc uid :exercise-line (at n)
                                 (merge {:exercise-line/set-id set-id
                                         :exercise-line/exercise-id set-id}
                                        extra)))
          second* (line user-id set-a 2)
          first*  (line user-id set-b 1)
          docs    [second* first*
                   (line user-id set-a 3 {::sm/deleted-at (at 4)})
                   (line other set-a 5)
                   (line user-id (UUID/randomUUID) 6)]]
      (with-open [node (test-xtdb-node docs)]
        (is (= (mapv :xt/id [first* second*])
               (mapv :xt/id (queries/lines-for-sets (xt/db node) user-id
                                                    #{set-a set-b}))))
        (is (= [] (queries/lines-for-sets (xt/db node) user-id #{})))))))

(deftest exercise-labels-for-user-test
  (testing "index-only labels: owner-scoped, live, sorted case-insensitively"
    (let [user-id (UUID/randomUUID)
          created (t/instant "2026-07-29T12:00:00Z")
          ex      (fn [uid label & [extra]]
                    (workout-doc uid :exercise created
                                 (merge {:exercise/label label} extra)))
          squat   (ex user-id "squat")
          bench   (ex user-id "Bench")
          docs    [squat bench
                   (ex user-id "Deleted" {::sm/deleted-at created})
                   (ex (UUID/randomUUID) "Another user's")]]
      (with-open [node (test-xtdb-node docs)]
        (is (= [{:xt/id (:xt/id bench) :exercise/label "Bench"}
                {:xt/id (:xt/id squat) :exercise/label "squat"}]
               (queries/exercise-labels-for-user (xt/db node) user-id)))))))

(deftest recent-lines-for-user-test
  (let [user-id (UUID/randomUUID)
        ex-id   (UUID/randomUUID)
        days    #(t/<< (t/now) (t/new-duration % :days))
        mk-set  (fn [uid beginning]
                  (workout-doc uid :exercise-set beginning
                               {:exercise-set/session-id (UUID/randomUUID)
                                :exercise-set/beginning beginning}))
        mk-line (fn [uid ex-set created & [extra]]
                  (workout-doc uid :exercise-line created
                               (merge {:exercise-line/set-id (:xt/id ex-set)
                                       :exercise-line/exercise-id ex-id}
                                      extra)))
        newest  (mk-set user-id (days 1))
        older   (mk-set user-id (days 10))
        ancient (mk-set user-id (days 400))
        ;; Described after the fact: created after `newest`'s line, but its
        ;; set is older, and the set is what recency follows.
        late    (mk-line user-id older (days 0))
        early   (mk-line user-id older (days 10))
        top     (mk-line user-id newest (days 1))
        old     (mk-line user-id ancient (days 400))
        docs    [newest older ancient late early top old
                 (mk-line user-id newest (days 1) {::sm/deleted-at (days 0)})
                 (mk-line (UUID/randomUUID) newest (days 0))]]
    (with-open [node (test-xtdb-node docs)]
      (let [db (xt/db node)]
        (testing "newest set first, newest line first within a set"
          (is (= (mapv :xt/id [top late early])
                 (mapv :xt/id (queries/recent-lines-for-user
                               db user-id 10 :since (days 120))))))
        (testing "limit truncates"
          (is (= [(:xt/id top)]
                 (mapv :xt/id (queries/recent-lines-for-user
                               db user-id 1 :since (days 120))))))
        (testing "without since, all history is read"
          (is (= (mapv :xt/id [top late early old])
                 (mapv :xt/id (queries/recent-lines-for-user db user-id 10)))))
        (testing "an empty window is empty, not a fallback"
          (is (= [] (queries/recent-lines-for-user
                     db user-id 10 :since (t/>> (t/now) (t/new-duration 1 :days))))))))))

(deftest recent-sessions-for-user-test
  (testing "newest first, limited, owner-scoped, deleted dropped"
    (let [user-id (UUID/randomUUID)
          at      #(t/instant (str "2026-07-2" % "T12:00:00Z"))
          sess    (fn [uid n & [extra]]
                    (workout-doc uid :exercise-session (at n)
                                 (merge {:exercise-session/beginning (at n)} extra)))
          s1      (sess user-id 1)
          s2      (sess user-id 2)
          s3      (sess user-id 3)
          docs    [s1 s2 s3
                   (sess user-id 4 {::sm/deleted-at (at 5)})
                   (sess (UUID/randomUUID) 5)]]
      (with-open [node (test-xtdb-node docs)]
        (is (= (mapv :xt/id [s3 s2])
               (mapv :xt/id (queries/recent-sessions-for-user
                             (xt/db node) user-id 2))))))))

;; ---------------------------------------------------------------------------
;; Windowed / merged activity reads
;; ---------------------------------------------------------------------------

(defn- ago
  "An instant `days` before now."
  [days]
  (t/<< (t/now) (t/new-duration days :days)))

(defn- ahead
  "An instant `days` after now."
  [days]
  (t/>> (t/now) (t/new-duration days :days)))

(deftest windowed-scan-test
  (testing "the range-driven scan returns only this user's in-window rows"
    (with-open [node (test-xtdb-node [])]
      (let [ctx        (get-context node)
            user-id    (UUID/randomUUID)
            other-id   (UUID/randomUUID)
            mk!        (fn [uid label ts]
                         (mutations/create-entity!
                          ctx
                          {:entity-key :cruddy
                           :data (merge (create-valid-cruddy-data uid)
                                        {:cruddy/label     label
                                         :cruddy/timestamp ts})}))
            recent     (mk! user-id "recent" (ago 2))
            older      (mk! user-id "older" (ago 20))
            _stale     (mk! user-id "stale" (ago 400))
            _theirs    (mk! other-id "theirs" (ago 1))
            tuples     (queries/windowed-scan (xt/db node) user-id :cruddy
                                              :cruddy/timestamp (ago 90))]
        (testing "newest first, window-bounded, user-scoped"
          (is (= [recent older] (mapv first tuples))))
        (testing "a window with nothing in it comes back empty rather than falling back"
          (is (= [] (vec (queries/windowed-scan (xt/db node) user-id :cruddy
                                                :cruddy/timestamp (ahead 1))))))))))

(deftest all-entities-for-user-since-test
  (testing ":since bounds the scan without changing filtering or ordering"
    (with-open [node (test-xtdb-node [])]
      (let [ctx     (get-context node)
            user-id (UUID/randomUUID)
            mk!     (fn [label ts extra]
                      (mutations/create-entity!
                       ctx
                       {:entity-key :cruddy
                        :data (merge (create-valid-cruddy-data user-id)
                                     {:cruddy/label     label
                                      :cruddy/timestamp ts}
                                     extra)}))
            newest  (mk! "newest" (ago 1) {})
            middle  (mk! "middle" (ago 5) {})
            _hidden (mk! "sensitive" (ago 2) {:cruddy/sensitive true})
            _old    (mk! "old" (ago 300) {})
            windowed (queries/all-entities-for-user
                      (xt/db node) user-id :cruddy
                      :order-key :cruddy/timestamp
                      :order-direction :desc
                      :since (ago 60))]
        (is (= [newest middle] (mapv :xt/id windowed))
            "in-window, newest first, sensitive still filtered")
        (is (= [newest middle]
               (mapv :xt/id (queries/all-entities-for-user
                             (xt/db node) user-id :cruddy
                             :order-key :cruddy/timestamp
                             :order-direction :desc
                             :since (ago 60)
                             :limit 2)))
            ":limit still applies inside the window")))))

(deftest recent-activity-across-types-test
  (testing "one merged read across types, ordered, filtered and windowed"
    (with-open [node (test-xtdb-node [])]
      (let [ctx      (get-context node)
            user-id  (UUID/randomUUID)
            other-id (UUID/randomUUID)
            habit-id (mutations/create-entity!
                      ctx
                      {:entity-key :habit
                       :data {:user/id user-id :habit/label "Test Habit"}})
            mk-habit-log! (fn [uid ts]
                            (mutations/create-entity!
                             ctx
                             {:entity-key :habit-log
                              :data {:user/id             uid
                                     :habit-log/timestamp ts
                                     :habit-log/time-zone "UTC"
                                     :habit-log/habit-ids #{habit-id}}}))
            mk-cruddy!    (fn [uid label ts extra]
                            (mutations/create-entity!
                             ctx
                             {:entity-key :cruddy
                              :data (merge (create-valid-cruddy-data uid)
                                           {:cruddy/label     label
                                            :cruddy/timestamp ts}
                                           extra)}))
            hl-new     (mk-habit-log! user-id (ago 1))
            cr-mid     (mk-cruddy! user-id "mid" (ago 3) {})
            hl-old     (mk-habit-log! user-id (ago 10))
            _future    (mk-cruddy! user-id "future" (ahead 5) {})
            _stale     (mk-cruddy! user-id "stale" (ago 400) {})
            _sensitive (mk-cruddy! user-id "sensitive" (ago 2)
                                   {:cruddy/sensitive true})
            _theirs    (mk-habit-log! other-id (ago 1))
            opts       {:entity-types ["habit-log" "cruddy"]
                        :order-keys   {"habit-log" :habit-log/timestamp
                                       "cruddy"    :cruddy/timestamp}
                        :since        (ago 90)
                        :limit        50}
            result     (queries/recent-activity-across-types
                        (xt/db node) user-id opts)]
        (testing "merged newest-first across both types"
          (is (= [hl-new cr-mid hl-old] (mapv :xt/id result))))
        (testing "future-dated, out-of-window, other-user and sensitive rows are all absent"
          (let [ids (set (map :xt/id result))]
            (is (not (contains? ids _future)))
            (is (not (contains? ids _stale)))
            (is (not (contains? ids _sensitive)))
            (is (not (contains? ids _theirs)))))
        (testing "show-sensitive opts the hidden row back in"
          (is (contains?
               (set (map :xt/id (queries/recent-activity-across-types
                                 (xt/db node) user-id
                                 (assoc opts :user-settings
                                        {:show-sensitive true
                                         :show-archived  true}))))
               _sensitive)))
        (testing "limit caps the merged head"
          (is (= [hl-new] (mapv :xt/id (queries/recent-activity-across-types
                                        (xt/db node) user-id
                                        (assoc opts :limit 1))))))
        (testing "full-since materializes past the limit so counts stay exact"
          (is (= [hl-new cr-mid]
                 (mapv :xt/id (queries/recent-activity-across-types
                               (xt/db node) user-id
                               (assoc opts :limit 1 :full-since (ago 5)))))))
        (testing "max-pull caps what full-since can ask for"
          (is (= [hl-new]
                 (mapv :xt/id (queries/recent-activity-across-types
                               (xt/db node) user-id
                               (assoc opts :limit 1 :full-since (ago 90)
                                      :max-pull 1))))))
        (testing "an empty window returns nothing, leaving the fallback to the caller"
          (is (= [] (queries/recent-activity-across-types
                     (xt/db node) user-id (assoc opts :since (ahead 1))))))))))

;; ---------------------------------------------------------------------------
;; Running-timer flag read path
;; ---------------------------------------------------------------------------

(defn- old-active-timer-ids
  "The set-difference implementation `active-timers-for-user` replaced, kept as
   the oracle: 'has a beginning' minus 'has an end', then the same
   deleted/sensitive/archived filtering on the pulled documents."
  [db user-id beginning-key end-key parent-key]
  (let [ended    (into #{}
                       (map first)
                       (biff/q db {:find '[?e] :where [['?e end-key]]}))
        excluded (into #{}
                       (map first)
                       (biff/q db
                               '{:find  [?p]
                                 :where [[?p :user/id user-id]
                                         (or [?p :project/sensitive true]
                                             [?p :project/archived true])]
                                 :in    [user-id]}
                               user-id))]
    (->> (biff/q db
                 {:find  '[?e]
                  :where [['?e :user/id 'user-id]
                          ['?e beginning-key]]
                  :in    '[user-id]}
                 user-id)
         (map first)
         (remove ended)
         (map #(xt/entity db %))
         (remove #(get % :tech.jgood.gleanmo.schema.meta/deleted-at))
         (remove #(excluded (get % parent-key)))
         (map :xt/id)
         set)))

(defn- project-log-fixture
  "Running, stopped, deleted, sensitive-parent, archived-parent and
   other-user timers — one of each."
  [ctx user-id]
  (let [project    (fn [label & kvs]
                     (mutations/create-entity!
                      ctx {:entity-key :project
                           :data (into {:user/id       user-id
                                        :project/label label}
                                       (apply hash-map kvs))}))
        plain      (project "Plain")
        sensitive  (project "Sensitive" :project/sensitive true)
        archived   (project "Archived" :project/archived true)
        log        (fn [project-id & {:keys [end owner]}]
                     (mutations/create-entity!
                      ctx {:entity-key :project-log
                           :data (cond-> {:user/id (or owner user-id)
                                          :project-log/project-id project-id
                                          :project-log/beginning  (t/now)
                                          :project-log/time-zone  "UTC"}
                                   end (assoc :project-log/end (t/now)))}))
        running    (log plain)
        deleted    (log plain)]
    (mutations/soft-delete-entity! ctx {:entity-key :project-log
                                        :entity-id  deleted})
    {:running   running
     :stopped   (log plain :end true)
     :deleted   deleted
     :sensitive (log sensitive)
     :archived  (log archived)
     :theirs    (log plain :owner (UUID/randomUUID))}))

(deftest active-timers-for-user-flag-parity-test
  (testing "the flag lookup returns what the set difference returned"
    (with-open [node (test-xtdb-node [])]
      (let [ctx     (get-context node)
            user-id (UUID/randomUUID)
            ids     (project-log-fixture ctx user-id)
            db      (xt/db node)
            actual  (set (map :xt/id
                              (queries/active-timers-for-user
                               db user-id :project-log
                               :project-log/beginning :project-log/end)))]
        (is (= #{(:running ids)} actual))
        (is (= (old-active-timer-ids db user-id
                                     :project-log/beginning :project-log/end
                                     :project-log/project-id)
               actual))))))

(deftest active-timers-for-user-stale-flag-test
  (testing "a flagged document carrying an end is filtered out, logged, and
            triggers no write — the read path takes db, not ctx"
    (with-open [node (test-xtdb-node [])]
      (let [ctx     (get-context node)
            user-id (UUID/randomUUID)
            good    (mutations/create-entity!
                     ctx {:entity-key :exercise-session
                          :data {:user/id user-id
                                 :exercise-session/beginning (t/now)}})
            phantom (UUID/randomUUID)]
        ;; Planted past the derivation, the way a stray write path would.
        (biff/submit-tx ctx
                        [{:db/doc-type    :exercise-session
                          :xt/id          phantom
                          :tech.jgood.gleanmo.schema.meta/type :exercise-session
                          :tech.jgood.gleanmo.schema.meta/created-at (t/now)
                          :user/id        user-id
                          :exercise-session/beginning (t/now)
                          :exercise-session/end       (t/now)
                          :exercise-session/running   true}])
        (let [before (::xt/tx-id (xt/latest-completed-tx node))
              logged (atom [])
              result (with-redefs [log/log*
                                   (fn [_ level _ message]
                                     (swap! logged conj [level message]))]
                       (queries/active-timers-for-user
                        (xt/db node) user-id :exercise-session
                        :exercise-session/beginning :exercise-session/end))]
          (is (= [good] (mapv :xt/id result)))
          (is (some (fn [[level message]]
                      (and (= :warn level)
                           (str/includes? (str message) (str phantom))))
                    @logged))
          (is (= before (::xt/tx-id (xt/latest-completed-tx node)))
              "the read must not repair; the daily sweep does that")
          (is (= true (:exercise-session/running
                       (xt/entity (xt/db node) phantom)))))))))

(deftest running-flag-audit-test
  (testing "both directions of disagreement are reported, unfiltered by the
            display flags that govern what a user is shown"
    (with-open [node (test-xtdb-node [])]
      (let [ctx     (get-context node)
            user-id (UUID/randomUUID)
            open    (mutations/create-entity!
                     ctx {:entity-key :exercise-session
                          :data {:user/id user-id
                                 :exercise-session/beginning (t/now)}})
            stopped (mutations/create-entity!
                     ctx {:entity-key :exercise-session
                          :data {:user/id user-id
                                 :exercise-session/beginning (t/now)
                                 :exercise-session/end (t/now)}})
            missing-id (UUID/randomUUID)
            phantom-id (UUID/randomUUID)]
        (biff/submit-tx
         ctx
         [{:db/doc-type :exercise-session
           :xt/id       missing-id
           :tech.jgood.gleanmo.schema.meta/type :exercise-session
           :tech.jgood.gleanmo.schema.meta/created-at (t/now)
           :user/id     user-id
           :exercise-session/beginning (t/now)}
          {:db/doc-type :exercise-session
           :xt/id       phantom-id
           :tech.jgood.gleanmo.schema.meta/type :exercise-session
           :tech.jgood.gleanmo.schema.meta/created-at (t/now)
           :user/id     user-id
           :exercise-session/beginning (t/now)
           :exercise-session/end       (t/now)
           :exercise-session/running   true}])
        (let [{:keys [missing phantom]}
              (-> (queries/running-flag-audit (xt/db node)
                                              :exercise-session/beginning
                                              :exercise-session/end
                                              :exercise-session/running)
                  (update :missing set)
                  (update :phantom set))]
          (is (= #{missing-id} missing))
          (is (= #{phantom-id} phantom))
          ;; Agreeing documents are not reported, in either direction.
          (is (not (contains? missing open)))
          (is (not (contains? phantom stopped))))))))
