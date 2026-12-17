(ns auto-core.error-test
  (:require
   [auto-core.error :as sut]
   #?(:clj [clojure.test :refer [deftest is]]
      :cljs [cljs.test :refer [deftest is] :include-macros true])))

(deftest try-all-test
  (is (= 3 (sut/try-all (+ 1 2) (constantly :caught))) "Without error, the value of the expression")
  (is (= "boom" (sut/try-all (throw (ex-info "boom" {})) ex-message))
      "An ex-info is caught, given to the handler")
  (is (= :caught
         (sut/try-all (throw #?(:clj (IllegalStateException. "host")
                                :cljs (js/Error. "host")))
                      (constantly :caught)))
      "A host error is caught")
  (is (= 2 (let [x 1] (sut/try-all (throw (ex-info "boom" {})) (fn [_] (inc x)))))
      "The handler sees the locals")
  #?(:cljs (is (= "any" (sut/try-all (throw "any") identity))
               "In JavaScript, any thrown value is caught")))
