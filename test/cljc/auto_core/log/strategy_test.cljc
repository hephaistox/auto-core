(ns auto-core.log.strategy-test
  "REQ-NFR-003 : the protocol of a log strategy, in Clojure and in ClojureScript."
  (:require
   #?(:clj [clojure.test :refer [deftest is]]
      :cljs [cljs.test :refer [deftest is] :include-macros true])
   [auto-core.log.strategy :as sut]))

(def fixed
  (reify
   sut/Strategy
     (apply-strategy [_ ns level] (if (= :fatal level) [::loud] [(keyword ns)]))
     (rule-ids [_] [::loud])))

(deftest strategy-test
  (is (= [::loud] (sut/apply-strategy fixed "a.b" :fatal)))
  (is (= [:a.b] (sut/apply-strategy fixed "a.b" :info)))
  (is (= [::loud] (sut/rule-ids fixed))))
