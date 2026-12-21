(ns auto-core.log.print
  "Simple print namespace, most likely used just temporarily.
trace -> debug -> info -> warn -> error -> fatal"
  (:require
   [auto-core.log.mask :as log-mask]
   [cljs.pprint        :as pp]
   [clojure.string     :as str]))

(defn get-logger
  "The logger version for js console is based in the order found in that [article](https://www.atatus.com/blog/javascript-logging-basic-tips/)

  Params
  * `level`"
  [level]
  (case level
    :trace js/console.log
    :debug js/console.debug
    :info js/console.info
    :warn js/console.warn
    (:error :fatal) js/console.error
    js/console.log))

(defn- one-liner-print
  "`elt` as written in the log: maps, sets and vectors are pretty printed, as on the JVM."
  [elt]
  (if (or (map? elt) (set? elt) (vector? elt))
    (-> elt
        pp/pprint
        with-out-str
        str/trimr)
    elt))

(defn message-str
  "The text written for `message`, sensitive keys masked and data pretty printed."
  [message]
  (str/join " " (map one-liner-print (log-mask/mask-all message))))

(defn log-fn
  "* ignored
  * `level`
  * `message`"
  [_ level & message]
  (let [logger (get-logger level)] (logger (message-str message))))
