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
    (is (= {:foo "bar"}
           (sut/add-default [:map
                             [:foo {:default "bar"}
                              :string]]
                            {}))))
  (testing "Schemas of the registry, e.g. malli.util ones, are accepted"
    (is (= {:a 1
            :b 2}
           (sut/add-default [:merge
                             [:map
                              [:a {:default 1}
                               :int]]
                             [:map
                              [:b {:default 2}
                               :int]]]
                            {})))))

(deftest close-map-schema-test
  (testing "A map without properties is closed"
    (is (= [:map {:closed true}
            [:a :int]]
           (sut/close-map-schema [:map [:a :int]])))
    (is (not (sut/validate-data (sut/close-map-schema [:map [:a :int]])
                                {:a 1
                                 :b 2}))))
  (testing "A map with properties keeps them, and is closed"
    (is (= [:map {:closed true
                  :title "t"}
            [:a :int]]
           (sut/close-map-schema [:map {:title "t"}
                                  [:a :int]])))))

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

(deftest coerce-test
  (testing "A string that represents a whole value is converted"
    (is (= {:data 42} (sut/coerce :int "42")))
    (is (= {:data 4.5} (sut/coerce :double "4.5")))
    (is (= {:data true} (sut/coerce :boolean "true")))
    (is (= {:data {:n 7
                   :tags [:a :b]}}
           (sut/coerce [:map [:n :int] [:tags [:vector :keyword]]]
                       {:n "7"
                        :tags ["a" "b"]}))))
  (testing "A string that represents only a part of the value is refused"
    (is (= "42abc" (:data (sut/coerce :int "42abc"))))
    (is (some? (:error (sut/coerce :int "42abc"))))
    (is (some? (:error (sut/coerce :int "4.5"))))
    (is (some? (:error (sut/coerce :double "4.5x"))))
    (is (some? (:error (sut/coerce [:map [:n :int]] {:n "7x"})))))
  (testing "Values already of the expected type are kept" (is (= {:data 42} (sut/coerce :int 42))))
  (testing "Schemas of malli.util are recognized"
    (is (= {:data {:a 1
                   :b 2}}
           (sut/coerce [:merge [:map [:a :int]] [:map [:b :int]]]
                       {:a "1"
                        :b "2"})))))

(deftest validated-test
  (testing "Conforming data is returned as it is"
    (is (= [:fr] (sut/validated [:sequential :keyword] [:fr] "Invalid"))))
  (testing "Other data is refused with the message and the explained error"
    (let [e (try (sut/validated [:sequential :keyword] ["fr"] "Invalid")
                 (catch #?(:clj Exception
                           :cljs :default)
                   e
                   e))]
      (is (= "Invalid" (ex-message e)))
      (is (= {:error [["should be a keyword"]]
              :schema [:sequential :keyword]
              :data ["fr"]}
             (ex-data e))))))
