(ns auto-core.web.domain.form-test
  (:require
   [auto-core.web.domain.form       :as sut]
   [clojure.string                  :as str]
   [clojure.test.check.clojure-test :refer [defspec]]
   [clojure.test.check.generators   :as gen]
   [clojure.test.check.properties   :as prop]
   #?(:clj [clojure.test :refer [deftest is]]
      :cljs [cljs.test :refer-macros [deftest is]])))

(def ^:private fields
  {"email" 5
   "lang" 2})

(deftest problem-test
  (is (nil? (sut/problem fields {"email" "12345"})))
  (doseq [blank ["" " " "\t\n" "\u001f" "\u2003"]]
    (is (nil? (sut/problem fields {sut/trap blank})) "a separator is a blank too"))
  ;; A no-break space is not a separator of Unicode: refused on every platform
  (doseq [filled ["x" " x" "\u00a0"]] (is (= :trap (sut/problem fields {sut/trap filled}))))
  (is (= :too-long (sut/problem fields {"email" "123456"})))
  (is (= :too-long (sut/problem fields {sut/token-field (str/join (repeat 65 "x"))})))
  (is (= :repeated-field (sut/problem fields {"email" ["1" "2"]})))
  (is (= :unknown-field (sut/problem fields {"mail" "1"}))))

(def ^:private blanks (set "\t\n\u000b\f\r\u001c\u001d\u001e\u001f "))

(defspec only-the-fields-named-pass-test
         ;; Whatever is sent: what is let through holds the fields named, once each, none too long (socle:REQ-SEC-004)
         300
         (prop/for-all [sent
                        (gen/map (gen/one-of [(gen/elements ["email" "lang" sut/trap]) gen/string])
                                 (gen/one-of [gen/string (gen/vector gen/string 2)]))]
                       (= (nil? (sut/problem fields sent))
                          (every? (fn [[field value]]
                                    (and (string? value)
                                         (cond
                                           (= sut/trap field) (every? blanks value)
                                           (= sut/token-field field) (<= (count value) 64)
                                           :else (<= (count value) (get fields field -1)))))
                                  sent))))

(deftest with-token-test
  (is (= (str
          "<form method=\"post\" action=\"/a\"><input type=\"hidden\" name=\"token\" value=\"T\" />"
          "</form><form method=\"get\"></form>")
         (sut/with-token "<form method=\"post\" action=\"/a\"></form><form method=\"get\"></form>"
                         "T"))))
