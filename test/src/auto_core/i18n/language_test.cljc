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

(deftest make-automaton-core-languages-validated-test
  (testing "Languages of the application are checked when built"
    (is (thrown? #?(:clj Exception
                    :cljs :default)
                 (sut/make-automaton-core-languages {:de "Deutsch"})))))
