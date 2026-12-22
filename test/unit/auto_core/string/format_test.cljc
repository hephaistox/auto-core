(ns auto-core.string.format-test
  "REQ-NFR-003 : string formatting, the same in Clojure and in ClojureScript."
  (:require
   #?(:clj [clojure.test :refer [deftest is]]
      :cljs [cljs.test :refer [deftest is] :include-macros true])
   [auto-core.string.format :as sut]))

(deftest f-test
  (is (= "a-3" (sut/f "%s-%d" "a" 3)))
  (is (= "plain" (sut/f "plain")) "Without argument")
  (is (= "100%" (sut/f "%d%%" 100))
      "REQ-TXT-001 the directives %s, %d and %% give the same text on both sides"))

(deftest print-test
  (is (= "a-3" (with-out-str (sut/pf "%s-%d" "a" 3))))
  (is (= "a-3\n" (with-out-str (sut/pfln "%s-%d" "a" 3)))))
