(ns auto-core.os.colorized-text-test
  (:require
   [auto-core.os.colorized-text :as sut]
   #?(:clj [clojure.test :refer [deftest is]]
      :cljs [cljs.test :refer [deftest is] :include-macros true])))

(deftest cursor-moves-test
  (is (= "\u001b[3;5H" (sut/move-to 3 5)))
  (is (= "\u001b[2E" (sut/move-bol-down 2)))
  (is (= "\u001b[2F" (sut/move-bol-up 2)))
  (is (= "\u001b[7G" (sut/move-column 7))))
