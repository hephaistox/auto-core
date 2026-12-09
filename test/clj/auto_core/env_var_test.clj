(ns auto-core.env-var-test
  (:require
   [auto-core.env-var :as sut]
   [clojure.test      :refer [deftest is]]))

(deftest setting-test
  (is (= 7 (sut/setting {"X" " 7 "} "X" 1 sut/parse-long*)))
  (is (= 1 (sut/setting {} "X" 1 sut/parse-long*)) "absent: the default")
  (is (= 1 (sut/setting {"X" ""} "X" 1 sut/parse-long*)) "blank: the default")
  (is (= 1 (sut/setting {"X" "seven"} "X" 1 sut/parse-long*))
      "unparsable: the default, not a crash")
  (is (= 2.5 (sut/setting {"X" "2.5"} "X" 1.0 sut/parse-double*)))
  (is (= {:contact {:max 5}} (sut/setting {"L" "{:contact {:max 5}}"} "L" {} sut/parse-edn-map)))
  (is (= {} (sut/setting {"L" "[1 2]"} "L" {} sut/parse-edn-map)) "not a map: the default"))
