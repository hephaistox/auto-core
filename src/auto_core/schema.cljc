(ns auto-core.schema
  "Validate the data against the schema.

  Is a proxy for malli"
  (:require
   [malli.core      :as malli]
   [malli.error     :as malli-error]
   [malli.transform :as malli-transform]
   [malli.util      :as malli-util]))

(def registry (merge (malli/default-schemas) (malli-util/schemas)))

(defn close-map-schema
  "Turn a map schema into a closed one, whether it has properties or not."
  [[schema-type properties :as map-schema]]
  (if (map? properties)
    (assoc (vec map-schema) 1 (assoc properties :closed true))
    (into [schema-type {:closed true}]
          (rest map-schema))))

(defn validate-data
  "Return true if the data is matching the schema
  Params:
  * `schema` schema to match
  * `data` data to check appliance to schema"
  [schema data]
  (-> schema
      (malli/schema {:registry registry})
      (malli/validate data)))

(defn validate-data-humanize
  "Returns nil if valid, the error message otherwise.

  Params:
  * `schema` schema to match
  * `data` data to check appliance to schema"
  [schema data]
  (when-not (-> schema
                (malli/schema {:registry registry})
                (validate-data data))
    {:error (-> (malli/explain schema data {:registry registry})
                malli-error/with-spell-checking
                malli-error/humanize)
     :schema schema
     :data data}))

(defn validated
  "`data` when it conforms to `schema`; otherwise throws an `ex-info` with `message` and the refusal of
  `validate-data-humanize`. For the constructors, which validate their parameters once, when they build, not at each
  use (REQ-SCH-009)."
  [schema data message]
  (if-let [refusal (validate-data-humanize schema data)]
    (throw (ex-info message refusal))
    data))

(defn validate
  "Test the schema parameter is valid

  Params:
  * `schema` schema to test"
  [schema]
  (try (malli/schema schema {:registry registry})
       true
       (catch #?(:clj Exception
                 :cljs :default)
         _
         false)))

(defn validate-humanize
  "Test the schema parameter is valid
  Returns a humanize message about the error
  Returns nil if valid

  Params:
  * `schema` schema to test"
  [schema]
  (try (malli/schema schema {:registry registry})
       nil
       (catch #?(:clj Exception
                 :cljs :default)
         _
         (str "Schema not valid: " schema))))

(defn add-default
  "Adds to `data` default values defined in the `schema`."
  [schema data]
  (malli/decode (malli/schema schema {:registry registry})
                data
                (malli-transform/default-value-transformer {::malli-transform/add-optional-keys
                                                            true})))

(defn coerce
  "Converts `data` received as strings (a request, a command line) to the types of `schema`, without loss: `\"42\"`
  becomes `42` for an `:int`, `\"42abc\"` is refused.

  Returns `{:data <converted data>}` when the converted data conforms to `schema`, otherwise the refusal of
  `validate-data-humanize`: `{:error <humanized error> :schema schema :data data}`, with the data as received."
  [schema data]
  (let [schema (malli/schema schema {:registry registry})
        converted (malli/decode schema data (malli-transform/string-transformer))]
    (if (malli/validate schema converted) {:data converted} (validate-data-humanize schema data))))
