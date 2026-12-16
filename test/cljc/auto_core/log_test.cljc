(ns auto-core.log-test
  "REQ-NFR-003 : the entry point of the log, in Clojure and in ClojureScript."
  (:require
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])
   [auto-core.log          :as sut]
   [auto-core.log.registry :as log-registry]
   [auto-core.log.strategy :as log-strategy]))

(deftest cljs-env?-test
  (is (true? (sut/cljs-env? {:ns 'a.b})) "A macro expanded in cljs has a namespace in its &env")
  (is (false? (sut/cljs-env? {})) "In clj it has none"))

(deftest stgy-test
  (let [stgy (sut/stgy)]
    (is (satisfies? log-strategy/Strategy stgy))
    (testing "Every logger it chooses is one it knows"
      (is (every? (set (log-strategy/rule-ids stgy))
                  (log-strategy/apply-strategy stgy "auto-core.log-test" :fatal))))
    (is (contains? (set (log-strategy/rule-ids stgy)) ::log-registry/no-op)
        "The no-op logger is always known")))
