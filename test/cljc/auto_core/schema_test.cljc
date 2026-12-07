(ns auto-core.schema-test
  (:require
   [auto-core.schema :as sut]
   [clojure.test     :refer [deftest is testing]]))

(deftest schema
  (testing "Valid schema" (is (sut/validate-data [:tuple :string :int] ["hey" 12])))
  (testing "Invalid schema, throws an exception"
    (is (not (sut/validate-data [:tuple :string :int] [12 12])))))

(deftest schema-test-test
  (testing "Valid schema returns true" (is (nil? (sut/validate-humanize [:vector :int]))))
  (testing "Invalid schema returns false"
    (is (some? (sut/validate-humanize nil)))
    (is (some? (sut/validate-humanize 12)))))

(deftest add-default-test
  (testing "Adds default values."
    (is (sut/add-default [:map
                          [:foo {:default "bar"}
                           :string]]
                         {}))))

(deftest validate-data-humanize-test
  (testing "Valid data returns nil"
    (is (nil? (sut/validate-data-humanize [:tuple :string :int] ["hey" 12]))))
  (testing "Invalid data returns the error"
    (is (some? (:error (sut/validate-data-humanize [:tuple :string :int] [12 12])))))
  (testing "Schemas of the registry, e.g. malli.util ones, are explained too"
    (is (= [:b]
           (-> (sut/validate-data-humanize [:merge [:map [:a :int]] [:map [:b :int]]]
                                           {:a 1
                                            :b "x"})
               :error
               keys)))))
