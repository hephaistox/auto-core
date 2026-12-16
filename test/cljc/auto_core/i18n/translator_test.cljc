(ns auto-core.i18n.translator-test
  "REQ-NFR-003 : the protocol of a translator, in Clojure and in ClojureScript."
  (:require
   #?(:clj [clojure.test :refer [deftest is]]
      :cljs [cljs.test :refer [deftest is] :include-macros true])
   [auto-core.i18n.translator         :as sut]
   [auto-core.i18n.translator.tempura :as tempura]))

(def echo
  (reify
   sut/Translator
     (default-languages [_] [:fr])
     (translate [_ lang-ids tr-id resources] [lang-ids tr-id resources])))

(deftest translator-test
  (is (= [:fr] (sut/default-languages echo)))
  (is (= [[:en :fr] :foo ["x"]] (sut/translate echo [:en :fr] :foo ["x"])))
  (is (satisfies? sut/Translator (tempura/make-translator [:fr] {:fr {:foo "bar"}}))
      "The tempura translator is one"))
