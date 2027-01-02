(ns auto-core.web.form-test
  (:require
   [auto-core.web.form :as sut]
   [clojure.string     :as str]
   [clojure.test       :refer [deftest is]]))

(def ^:private fields
  {"email" 5
   "lang" 2})

(deftest problem-test
  (is (nil? (sut/problem fields {"email" "12345"})))
  (is (= :trap (sut/problem fields {sut/trap "x"}))))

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
