(ns auto-core.http.request-test
  (:require
   [auto-core.http.request :as sut]
   [clojure.test           :refer [deftest is testing]]))

(deftest http-get-test
  (testing "Without options, the request is sent and its response is returned"
    (let [response (deref (sut/http-get "http://localhost:1") 5000 ::timeout)]
      (is (map? response))
      (is (some? (:error response)) "Nothing listens on port 1, the connection is refused"))))
