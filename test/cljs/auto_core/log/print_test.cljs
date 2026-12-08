(ns auto-core.log.print-test
  (:require
   [auto-core.log.print :as sut]
   [cljs.pprint         :as pp]
   [cljs.test           :refer          [deftest is testing]
                        :include-macros true]
   [clojure.string      :as str]))

(deftest message-str-test
  (testing "Short data stay on one line, after the text"
    (is (= "Hey {:a 1}" (sut/message-str ["Hey" {:a 1}]))))
  (testing "Data are pretty printed, as on the JVM"
    (let [data {:a (vec (range 100))}]
      (is (= (str/trimr (with-out-str (pp/pprint data))) (sut/message-str [data])))
      (is (str/includes? (sut/message-str [data]) "\n")))))
