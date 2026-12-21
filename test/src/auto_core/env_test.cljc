(ns auto-core.env-test
  (:require
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])
   [auto-core.env                 :as sut]
   [auto-core.log.static-ns-level :as log-static-ns-level]))

(deftest env-test (testing "The environment is a keyword, dev by default" (is (= :dev sut/env))))

(deftest production-rules-test
  (testing "Rules of an environment apply when the environment, a keyword, is the same"
    (let [rules [{:rule-id :prod
                  :env :production
                  :logger :auto-core.log.registry/print}
                 {:rule-id :default
                  :logger :auto-core.log.registry/text-based}]]
      (is (= [:prod :default]
             (map :rule-id (log-static-ns-level/filter-rules-by-env rules :production))))
      (is (= [:default] (map :rule-id (log-static-ns-level/filter-rules-by-env rules sut/env)))))))
