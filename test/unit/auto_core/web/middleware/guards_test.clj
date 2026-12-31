(ns auto-core.web.middleware.guards-test
  (:require
   [auto-core.web.middleware.guards :as sut]
   [clojure.string                  :as str]
   [clojure.test                    :refer [are deftest is testing]]))

(def ^:private ok
  (constantly {:status 200
               :headers {"A" "1"}}))

(defn- answered
  "The status of the answer to `request` behind `wrap`, and the event it caused."
  [wrap request]
  (let [events (atom [])
        handler (wrap ok (fn [kind _ detail] (swap! events conj [kind detail])))]
    [(:status (handler request)) @events]))

(deftest security-headers-test
  (let [policy (sut/content-security-policy "/csp-report" "https://accounts.example.org")
        headers (sut/security-headers policy "/csp-report" "fullscreen")
        answer ((sut/wrap-headers ok headers) {})]
    (is (= (assoc headers "A" "1") (:headers answer)))
    (is (nil? ((sut/wrap-headers (constantly nil) headers) {})) "no answer stays none")
    (is (str/includes? policy "form-action 'self' https://accounts.example.org; "))
    (is (str/includes? policy "report-uri /csp-report"))
    (is (= "csp=\"/csp-report\"" (headers "Reporting-Endpoints")))
    (is (str/includes? (headers "Permissions-Policy") "camera=(), "))
    (is (not (str/includes? (headers "Permissions-Policy") "fullscreen")))
    (is (str/includes? (sut/content-security-policy "/r") "form-action 'self'; "))))

(deftest refused-writes-test
  (testing "without HTTPS"
    (are [method proto expected] (= expected
                                    (answered sut/wrap-refuse-plain-http-writes
                                              {:request-method method
                                               :headers {"x-forwarded-proto" proto}}))
     :post "http"  [403 [[:plain-http-write nil]]]
     :post "https" [200 []]
     :post nil     [200 []]
     :get  "http"  [200 []]))
  (testing "from another site"
    (are [method headers expected] (= expected
                                      (answered sut/wrap-refuse-cross-site-writes
                                                {:request-method method
                                                 :headers (assoc headers "host" "example.org")}))
     :post {"sec-fetch-site" "cross-site"} [403 [[:cross-site-write nil]]]
     :post {"sec-fetch-site" "same-origin"} [200 []]
     :post {"origin" "https://other.org"} [403 [[:cross-site-write nil]]]
     :post {"origin" "null"} [403 [[:cross-site-write nil]]]
     :post {"origin" "https://example.org"} [200 []]
     :post {} [200 []]
     :get {"sec-fetch-site" "cross-site"} [200 []]))
  (testing "with a parameter in the address"
    (are [method query expected] (= expected
                                    (answered sut/wrap-refuse-write-query
                                              {:request-method method
                                               :query-string query}))
     :post "a=1" [400 [[:invalid-input "query"]]]
     :post ""    [200 []]
     :post nil   [200 []]
     :get  "a=1" [200 []])))

(deftest canonical-host-test
  (let [handler (sut/wrap-canonical-host ok
                                         {:host "example.org"
                                          :aliases #{"www.example.org"}
                                          :not-found (constantly {:status 404})})
        answer (fn [host uri query]
                 (let [{:keys [status headers]} (handler {:request-method :get
                                                          :uri uri
                                                          :query-string query
                                                          :headers {"host" host}})]
                   [status (get headers "Location")]))]
    (are [host uri query expected] (= expected (answer host uri query))
     "www.example.org"     "/fr/a"      "b=1"    [301 "https://example.org/fr/a?b=1"]
     "WWW.example.org:443" "/"          nil      [301 "https://example.org/"]
     "www.example.org"     "//evil.org" nil      [404 nil]
     "www.example.org"     "/a\r\nX: 1" nil      [404 nil]
     "www.example.org"     "/a"         "b=\r\n" [404 nil]
     "example.org"         "/fr/a"      nil      [200 nil]
     "other.org"           "/fr/a"      nil      [200 nil])
    (is (= 200
           (:status (handler {:request-method :post
                              :uri "/"
                              :headers {"host" "www.example.org"}})))
        "a write is not redirected")))

(deftest bounded-headers-test
  (let [handler (sut/wrap-bounded-headers ok 10)]
    (is (= 200 (:status (handler {:headers {"a" "123456789"}}))))
    (is (= 431
           (:status (handler {:headers {"a" "1234"
                                        "b" "12345"}}))))))

(deftest timeout-test
  (let [interrupted (promise)
        slow (fn [_]
               (try (Thread/sleep 10000) (catch InterruptedException _ (deliver interrupted true))))
        opts {:timeout-ms 20
              :retry-after-s 7}
        {:keys [status headers]} ((sut/wrap-timeout slow opts) {})]
    (is (= 503 status))
    (is (= "7" (headers "Retry-After")))
    (is (deref interrupted 5000 false) "the work is stopped")
    (is (= 200 (:status ((sut/wrap-timeout ok (assoc opts :timeout-ms 5000)) {}))))))
