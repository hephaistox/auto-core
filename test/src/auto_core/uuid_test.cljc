(ns auto-core.uuid-test
  (:require
   [auto-core.uuid :as sut]
   [clojure.test   :refer [deftest is]]))

(deftest unguessable
  (is (every? uuid? (repeatedly 10 #(sut/unguessable))) "check that generates proper uuid")
  (is (every? #(re-matches #"[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}"
                           (str %))
              (repeatedly 10 #(sut/unguessable)))
      "Version 4 uuids")
  (is (= 1000 (count (set (repeatedly 1000 #(sut/unguessable))))) "Unique"))
