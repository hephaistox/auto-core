(ns auto-core.log.fe-log
  "Factory generating log function"
  (:require
   [auto-core.log.fe-registry]
   [auto-core.log.registry :as log-registry]
   [auto-core.log.static-ns-level]
   [auto-core.log.strategy]
   [auto-core.log.terminal :as core-log-terminal])
  #?(:cljs (:require-macros [auto-core.log.fe-log])))

(defn logger-ids-to-logger-fns
  "The implementations of `logger-ids`; an id without one is discarded, and with none left, the log does nothing."
  [logger-ids]
  (or (->> logger-ids
           (keep #(get-in #?(:cljs auto-core.log.fe-registry/strategies-registry
                             :clj {})
                          [% :impl]))
           not-empty)
      [auto-core.log.fe-registry/no-op-fn]))

(defn- warn-unknown-loggers
  "At macro expansion, reports the ids of `logger-ids` that no strategy of the registry declares."
  [logger-ids]
  (when (sequential? logger-ids)
    (doseq [logger-id logger-ids
            :when (not (contains? log-registry/strategies-registry logger-id))]
      (core-log-terminal/log "WARN: Logging strategy is unknown for id: " logger-id))))

(defmacro log
  [logger-id level & message]
  (warn-unknown-loggers logger-id)
  (let [ns (str *ns*)
        log-fns `(auto-core.log.fe-log/logger-ids-to-logger-fns ~logger-id)]
    `((apply juxt ~log-fns) ~ns ~level ~@message)))

(defmacro log-exception
  "Logs `exception`, after `additional-message` when it is given, in one log."
  [logger-id level exception & additional-message]
  (warn-unknown-loggers logger-id)
  (let [ns (str *ns*)
        log-fns `(auto-core.log.fe-log/logger-ids-to-logger-fns ~logger-id)]
    `((apply juxt ~log-fns) ~ns ~level ~@additional-message ~exception)))

(defmacro log-data
  "Logs `data`, after `additional-message` when it is given, in one log."
  [logger-id level data & additional-message]
  (warn-unknown-loggers logger-id)
  (let [ns (str *ns*)
        log-fns `(auto-core.log.fe-log/logger-ids-to-logger-fns ~logger-id)]
    `((apply juxt ~log-fns) ~ns ~level ~@additional-message ~data)))

(defmacro log-format
  [logger-id level fmt & data]
  (warn-unknown-loggers logger-id)
  (let [ns (str *ns*)
        log-fns `(auto-core.log.fe-log/logger-ids-to-logger-fns ~logger-id)]
    `((apply juxt ~log-fns) ~ns ~level (format ~fmt ~@data))))
