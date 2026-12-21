(ns auto-core.log.be-registry
  "List of all known backend strategies"
  (:require
   [auto-core.log.mask     :as log-mask]
   [auto-core.log.registry :as log-registry]
   [auto-core.log.tools-logging]))

(defn no-op-fn [& _] nil)

(defn simple-print [_ns _level & msg] (apply println (log-mask/mask-all msg)))

(def strategies-registry
  "List of predefined strategies
  Look at clj and cljs implementations to have an understanding of that strategies implementation which may be different on both technologies.
  For instance, `:text-based` will be based on tools.logging on backend and console on frontend"
  {::log-registry/print {:description "Simple print"
                         :impl simple-print}
   ::log-registry/text-based
   {:description
    "Basic one - sends everything to flatten text (js/console for clojurescript and tools.logging for clojure)"
    :impl auto-core.log.tools-logging/log-fn}
   ::log-registry/no-op {:description "Deactivate that log"
                         :impl no-op-fn}})
