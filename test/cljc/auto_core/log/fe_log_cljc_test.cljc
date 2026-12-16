(ns auto-core.log.fe-log-cljc-test
  "REQ-NFR-003 : the loggers chosen by the frontend log, in Clojure and in ClojureScript."
  (:require
   #?(:clj [clojure.test :refer [deftest is]]
      :cljs [cljs.test :refer [deftest is] :include-macros true])
   [auto-core.log.fe-log      :as sut]
   [auto-core.log.fe-registry :as fe-registry]))

(deftest logger-ids-to-logger-fns-test
  (is (= [fe-registry/no-op-fn] (sut/logger-ids-to-logger-fns [:unknown/logger]))
      "With no known logger, the log does nothing")
  (is (= #?(:cljs [fe-registry/simple-print]
            :clj [fe-registry/no-op-fn])
         (sut/logger-ids-to-logger-fns [:auto-core.log.registry/print]))
      "A known logger has its implementation in cljs; in clj the frontend log logs nothing"))
