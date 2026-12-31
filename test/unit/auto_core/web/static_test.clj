(ns auto-core.web.static-test
  (:require
   [auto-core.web.static :as sut]
   [clojure.string       :as str]
   [clojure.test         :refer [deftest is testing]])
  (:import (java.util.zip GZIPInputStream)))

(def ^:private script "/js/menu.js")

(def ^:private files
  (assoc (sut/published [script] "auto_core/web")
         "/site.css" (sut/body (.getBytes "a{}") "text/css; charset=utf-8")
         "/a.png" (sut/body (.getBytes "image") "image/png")))

(defn- request
  [uri & [headers]]
  {:uri uri
   :request-method :get
   :headers headers})

(deftest published-test
  (is (= "text/javascript; charset=utf-8" (:content-type (files script))))
  (is (thrown-with-msg? clojure.lang.ExceptionInfo
                        #"missing, or of an unknown kind"
                        (sut/published ["/js/other.js"] "auto_core/web")))
  (testing "A style sheet is served without its comments nor its layout"
    (let [css (sut/published ["/css/print-base.css"] "auto_core/web")]
      (is (not (re-find #"/\*|\n|: \{" (String. ^bytes (:bytes (css "/css/print-base.css")))))))))

(deftest fingerprints-test
  (let [current (sut/fingerprinted files "/site.css")]
    (is (re-matches #"/site\.[0-9a-f]{8}\.css" current))
    (is (= "/other.css" (sut/fingerprinted files "/other.css")))
    (is (= (str "<link href=\"" current "\"><a href=\"/fr/\"><img src=\"/other.png\">")
           (sut/with-fingerprints
            files
            "<link href=\"/site.css\"><a href=\"/fr/\"><img src=\"/other.png\">")))
    (testing "kept a year under its hash, checked at each use otherwise"
      (is (str/includes? (get-in (sut/file files (request current)) [:headers "Cache-Control"])
                         "immutable"))
      (doseq [uri ["/site.css" "/site.00000000.css"]]
        (is (= "no-cache" (get-in (sut/file files (request uri)) [:headers "Cache-Control"])) uri)))
    (doseq [uri ["/deps.edn" "/../deps.edn" "/other.00000000.css" "/"]]
      (is (nil? (sut/file files (request uri))) uri))))

(deftest respond-test
  (testing "text is gzipped when accepted, an image never"
    (let [{:keys [headers body]} (sut/file files
                                           (request "/site.css" {"accept-encoding" "br, gzip"}))]
      (is (= "gzip" (headers "Content-Encoding")))
      (is (= "a{}" (slurp (GZIPInputStream. (java.io.ByteArrayInputStream. body))))))
    (is (nil? (get-in (sut/file files (request "/a.png" {"accept-encoding" "gzip"}))
                      [:headers "Content-Encoding"]))))
  (testing "nothing is sent again to who has it"
    (let [etag (get-in (sut/file files (request "/site.css")) [:headers "ETag"])
          again (sut/file files (request "/site.css" {"if-none-match" etag}))]
      (is (= 304 (:status again)))
      (is (nil? (:body again)))
      (is
       (= 404
          (:status
           (sut/respond (files "/site.css") (request "/x" {"if-none-match" etag}) 404 "no-store")))
       "an error is always said"))))
