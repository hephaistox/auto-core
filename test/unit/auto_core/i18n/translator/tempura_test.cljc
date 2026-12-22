(ns auto-core.i18n.translator.tempura-test
  (:require
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])
   [auto-core.i18n.language           :as core-lang]
   [auto-core.i18n.translator         :as core-translator]
   [auto-core.i18n.translator.tempura :as sut]))

(def dict-stub
  {:en {:foo "bar-en"}
   :fr {:foo "bar-fr"}})

(deftest tempura-missing-text-test
  (testing "All languages in the dictionary have a missing key"
    (is (= core-lang/dict-core-languages-ids (set (keys sut/tempura-missing-text))))
    (is (= core-lang/dict-core-languages-ids
           (->> (filter (fn [[_k v]] (:missing v)) sut/tempura-missing-text)
                (map first)
                set)))))

(deftest create-opts-test
  (testing "French is the fallback language, tempura options are well named"
    (is (= :fr (:default-locale (sut/create-opts dict-stub))))
    (is (contains? (sut/create-opts dict-stub) :cache-locales?))))

(deftest fallback-test
  (testing "A key missing in the requested language is translated in French"
    (is (= "seulement-fr"
           (-> (sut/make-translator [] {:fr {:only-fr "seulement-fr"}})
               (core-translator/translate [:en] :only-fr []))))))

(deftest TempuraTranslator-test
  (testing "Is the specified language working"
    (is (= (get-in sut/tempura-missing-text [:en :missing])
           (let [test-translator (sut/make-translator [:fr] sut/tempura-missing-text dict-stub)]
             (core-translator/translate test-translator [:en] :missing []))))
    (is (= (get-in sut/tempura-missing-text [:fr :missing])
           (let [test-translator (sut/make-translator [:en] sut/tempura-missing-text dict-stub)]
             (core-translator/translate test-translator [:fr] :missing [])))))
  (testing "If no language is specified during translation, is the default language used?"
    (is (= (get-in sut/tempura-missing-text [:fr :missing])
           (let [test-translator (sut/make-translator [:fr] sut/tempura-missing-text dict-stub)]
             (core-translator/translate test-translator [] :missing []))))
    (is (= (get-in sut/tempura-missing-text [:en :missing])
           (let [test-translator (sut/make-translator [:en] sut/tempura-missing-text dict-stub)]
             (core-translator/translate test-translator [] :missing [])))))
  (testing "Are the dictionaries found"
    (let [translator (sut/make-translator [:en] sut/tempura-missing-text dict-stub)]
      (is (= "bar-en"
             (-> translator
                 (core-translator/translate [] :foo []))
             (-> translator
                 (core-translator/translate [:en] :foo []))))
      (is (= "bar-fr"
             (-> (sut/make-translator [:en] sut/tempura-missing-text dict-stub)
                 (core-translator/translate [:fr] :foo [])))))))

(deftest make-translator-validated-test
  (testing "Languages and dictionaries are checked when the translator is built"
    (is (thrown? #?(:clj Exception
                    :cljs :default)
                 (sut/make-translator :fr dict-stub))
        "Languages not in a sequence")
    (is (thrown? #?(:clj Exception
                    :cljs :default)
                 (sut/make-translator [:fr] {"fr" {:foo "bar"}}))
        "A language of a dictionary which is not a keyword")))
