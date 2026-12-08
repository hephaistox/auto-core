(ns auto-core.log.be-log
  "This namespace works as a backend proxy for chosing the logging implementation.
   Macros in this namespace to log are chosen from `automaton-core.log`.
   Current structure is generic for logging level, as they are the same right now in sense of this proxy.
   In future it may develop if needed to e.g. have the same number of macros as in `automaton-core.log`."
  (:require
   [auto-core.log.be-registry :as log-be-registry]
   [auto-core.log.terminal    :as core-log-terminal]))

(defn- logger-ids-to-logger-fns
  "Based on logger-id chooses from registered strategies which logging function to use.
  An id without implementation is reported and discarded; with none left, the log does nothing."
  [logger-ids]
  (-> (reduce
       (fn [acc logger-id]
         (if-let [logger-strategy (get-in log-be-registry/strategies-registry [logger-id :impl])]
           (conj acc logger-strategy)
           (do (core-log-terminal/log "WARN: Logging strategy is nil for id: " logger-id) acc)))
       []
       logger-ids)
      not-empty
      (or [log-be-registry/no-op-fn])))

(defmacro log
  [logger-ids level & message]
  (let [ns *ns*
        log-fns (logger-ids-to-logger-fns logger-ids)]
    `((juxt ~@log-fns) ~ns ~level ~@message)))

(defmacro log-exception
  "Logs `exception`, after `additional-message` when it is given, in one log."
  [logger-ids level exception & additional-message]
  (let [ns *ns*
        log-fns (logger-ids-to-logger-fns logger-ids)]
    `((juxt ~@log-fns) ~ns ~level ~@additional-message ~exception)))

(defmacro log-data
  "Logs `data`, after `additional-message` when it is given, in one log."
  [logger-ids level data & additional-message]
  (let [ns *ns*
        log-fns (logger-ids-to-logger-fns logger-ids)]
    `((juxt ~@log-fns) ~ns ~level ~@additional-message ~data)))

(defmacro log-format
  [logger-ids level fmt & data]
  (let [ns *ns*
        log-fns (logger-ids-to-logger-fns logger-ids)]
    `((juxt ~@log-fns) ~ns ~level (format ~fmt ~@data))))
