(ns auto-core.log.fe-registry-test
  "REQ-NFR-003 : the frontend log strategies, in Clojure and in ClojureScript."
  (:require
   #?(:clj [clojure.test :refer [deftest is]]
      :cljs [cljs.test :refer [deftest is] :include-macros true])
   [auto-core.log.fe-registry :as sut]
   [auto-core.log.mask        :as log-mask]
   [auto-core.log.registry    :as log-registry]))

(deftest strategies-registry-test
  (is (= (set (keys log-registry/strategies-registry)) (set (keys sut/strategies-registry)))
      "The same strategies as the registry")
  (is (nil? (sut/no-op-fn "ns" :info "x")) "no-op does nothing"))

(deftest simple-print-test
  (log-mask/reset-sensitive-keys! #{:password})
  (is (= "a {:password ***}" (with-out-str (sut/simple-print "ns" :info "a" {:password "secret"})))
      "Printed with its sensitive keys masked")
  (log-mask/reset-sensitive-keys! #{}))
