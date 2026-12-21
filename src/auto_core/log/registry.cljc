(ns auto-core.log.registry "List all known strategies")

(def strategies-registry
  "List of predefined strategies
   Look at be-registry and fe-registry for implementations."
  {::print {:description "Simple print"}
   ::text-based
   {:description
    "Basic one - sends everything to flatten text (js/console for clojurescript and tools.logging for clojure)"}
   ::no-op {:description "Deactivate that log"}})
