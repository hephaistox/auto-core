(ns auto-core.i18n.language-test
  (:require
   [auto-core.i18n.language :as sut]
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])))

(deftest merge-languages-map-test
  (testing "Languages of every map are kept"
    (is (= {:fr {:id :fr}
            :en {:id :en}
            :pl {:id :pl}}
           (sut/merge-languages-map {:fr {}
                                     :en {}}
                                    {:pl {}}))))
  (testing "Data of the right maps prevail, the others are kept"
    (is (= {:fr {:lvl 2
                 :id :fr
                 :lvl2 3}
            :en {:lvl 1
                 :id :en}}
           (sut/merge-languages-map {:fr {:lvl 1}
                                     :en {:lvl 1}}
                                    {:fr {:lvl 2
                                          :lvl2 3}})))))

(deftest make-automaton-core-languages-test
  (let [languages (sut/make-automaton-core-languages {:fr {:foo :bar}
                                                      :de {:ui-text "DE"
                                                           :desc "Deutsch"}})]
    (testing "A language declared by the application only is kept, with its description"
      (is (= {:ui-text "DE"
              :desc "Deutsch"
              :id :de}
             (sut/language languages :de))))
    (testing "Base languages remain, and are enriched"
      (is (= #{:fr :en :pl :de} (sut/languages-ids languages)))
      (is (= {:core-dict? true
              :ui-text "FR"
              :desc "Français"
              :foo :bar
              :id :fr}
             (sut/language languages :fr))))
    (testing "Languages of the dictionary remain the base ones"
      (is (= #{:fr :en} (sut/dict-languages-ids languages))))))

(deftest get-lang-test
  (testing "Returning a language"
    (let [lang (sut/make-automaton-core-languages {:fr {:lvl 1}
                                                   :en {:lvl 1}}
                                                  {:fr {:lvl 2}})]
      (is (map? (sut/language lang :fr))))))

(defn- refusal
  "Data of the error raised when building `languages`, `nil` when they are accepted."
  [& languages]
  (try (apply sut/make-automaton-core-languages languages)
       nil
       (catch #?(:clj Exception
                 :cljs :default)
         e
         (ex-data e))))

(deftest make-automaton-core-languages-validated-test
  (testing
    "REQ-SCH-009: languages of the application are checked when built, the error tells which one and why"
    (is (= {:error {:de "the description of the language should be a map"}
            :data {:de "Deutsch"}}
           (refusal {:de "Deutsch"})))
    (is (= {:error {"de" "the language id should be a keyword"}
            :data {"de" {}}}
           (refusal {"de" {}})))
    (is (= {:error "should be a map of language ids to their description"
            :data [:de]}
           (refusal [:de]))))
  (testing "REQ-SCH-009: every map of languages is checked, not only the first one"
    (is (= {:de nil} (:data (refusal {:fr {}} {:de nil})))))
  (testing "Valid languages are accepted"
    (is (nil? (refusal)))
    (is (nil? (refusal {} {:de {:ui-text "DE"}})))))
