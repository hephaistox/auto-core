(ns auto-core.web.form-test
  (:require
   [auto-core.web.form              :as sut]
   [clojure.string                  :as str]
   [clojure.test                    :refer [deftest is]]
   [clojure.test.check.clojure-test :refer [defspec]]
   [clojure.test.check.generators   :as gen]
   [clojure.test.check.properties   :as prop]))

(def ^:private fields
  {"email" 5
   "lang" 2})

(deftest problem-test
  (is (nil? (sut/problem fields {"email" "12345"})))
  (is (nil? (sut/problem fields {sut/trap " "})))
  (is (nil? (sut/problem fields {sut/trap "\u001f"})) "a separator is a blank too")
  (is (= :trap (sut/problem fields {sut/trap "x"})))
  (is (= :too-long (sut/problem fields {"email" "123456"})))
  (is (= :too-long (sut/problem fields {sut/token-field (str/join (repeat 65 "x"))})))
  (is (= :repeated-field (sut/problem fields {"email" ["1" "2"]})))
  (is (= :unknown-field (sut/problem fields {"mail" "1"}))))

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
                                           (= sut/trap field)
                                           (every? #(Character/isWhitespace ^char %) value)
                                           (= sut/token-field field) (<= (count value) 64)
                                           :else (<= (count value) (get fields field -1)))))
                                  sent))))

(deftest token-test
  (let [token (sut/token "session")]
    (is (= token (sut/token "session")))
    (is (not= token (sut/token "another session")))
    (is (not (str/includes? token "session")))
    (is (= (str "<form method=\"post\" action=\"/a\"><input type=\"hidden\" name=\"token\" value=\""
                token
                "\" /></form><form method=\"get\"></form>")
           (sut/with-token "<form method=\"post\" action=\"/a\"></form><form method=\"get\"></form>"
                           token)))))

(deftest wrap-form-test
  (let [handler (sut/wrap-form :form-params fields (fn [_ problem] problem))
        token (sut/token "session")]
    (is (= {"email" "a"} (handler {:form-params {"email" "a"}})))
    (is (= {} (handler {:form-params {}})) "an empty form")
    (is (= :unknown-field (handler {:form-params {"other" "a"}})))
    (is (= :no-form
           (handler {:headers {"content-length" "12"}
                     :form-params {}}))
        "a body that is no form")
    (is (= {"email" "a"}
           (handler {:form-token token
                     :form-params {"email" "a"
                                   "token" token}}))
        "the handler does not see the token")
    (is (= :token
           (handler {:form-token token
                     :form-params {"email" "a"}})))
    (is (= :token
           (handler {:form-token token
                     :form-params {"token" ["a" "b"]}})))
    (is (= {} (handler {:form-params {"token" token}}))
        "a page left open since the visitor signed out")))
