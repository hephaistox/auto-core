(ns auto-core.http.request
  "Namespace for http requests"
  (:require
   [org.httpkit.client :as http]))

(defn http-get
  "Sends a GET request to `url`, with http-kit `opts`. Returns a promise of the response."
  ([url] (http-get url nil))
  ([url opts] (http/get url opts)))
