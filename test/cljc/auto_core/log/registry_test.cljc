(ns auto-core.log.registry-test
  "REQ-NFR-003 : the known log strategies, in Clojure and in ClojureScript."
  (:require
   #?(:clj [clojure.test :refer [deftest is]]
      :cljs [cljs.test :refer [deftest is] :include-macros true])
   [auto-core.log.registry :as sut]))

(deftest strategies-registry-test
  (is (= #{::sut/print ::sut/text-based ::sut/no-op} (set (keys sut/strategies-registry))))
  (is (every? (comp string? :description) (vals sut/strategies-registry)) "Each one is described"))
