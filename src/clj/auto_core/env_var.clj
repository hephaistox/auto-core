(ns auto-core.env-var
  "Settings read from environment variables: external services, limits, delays and numbers of attempts, so a test
  environment and the tests set them without changing the code. Each has a default, the production value; a value
  that is blank or does not parse is replaced by its default, logged when it does not parse, never fatal. The
  application lists its own variables.

  Not to be confused with `auto-core.env`, the execution environment (`:dev`, `:production`...)."
  (:require
   [auto-core.log  :as core-log]
   [clojure.edn    :as edn]
   [clojure.string :as str]))

(defn setting
  "The value of the environment variable `var` read by `parse`, else `default`. `env` is the variables map,
  the process's by default (tests)."
  ([var default parse] (setting (System/getenv) var default parse))
  ([env var default parse]
   (let [raw (get env var)]
     (if (str/blank? raw)
       default
       (try (parse raw)
            (catch Exception _
              (core-log/error (str var " does not parse, its default is used"))
              default))))))

(defn parse-long* [s] (Long/parseLong (str/trim s)))
(defn parse-double* [s] (Double/parseDouble (str/trim s)))
(defn parse-edn-map
  [s]
  (let [m (edn/read-string s)] (if (map? m) m (throw (ex-info "not a map" {})))))

(defn env-string [var default] (setting var default str/trim))
(defn env-long [var default] (setting var default parse-long*))
(defn env-double [var default] (setting var default parse-double*))
(defn env-edn-map "An EDN map, `{}` by default." [var] (setting var {} parse-edn-map))
