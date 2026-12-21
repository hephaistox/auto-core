(ns auto-core.log.tools-logging
  "Sends the logs of the JVM to clojure.tools.logging. auto-core imposes no logging backend: the application declares
  its own (log4j2, logback...); without one, tools.logging writes to java.util.logging.

   For more information read docs/tutorial/logging.md"
  (:require
   [auto-core.log.mask    :as log-mask]
   [auto-core.string      :as core-string]
   [clojure.pprint        :as pp]
   [clojure.tools.logging :as l]))

(defn- one-liner-print
  "Prepare the element `elt` to display in the print
           Params:
            * `elt` data to show, which type will be checked"
  [elt]
  (if (or (map? elt) (set? elt) (vector? elt))
    (-> elt
        pp/pprint
        with-out-str
        core-string/remove-last-character)
    elt))

(defn log-fn
  [ns level & message]
  (l/log ns level nil (apply str "" (map one-liner-print (log-mask/mask-all message)))))
