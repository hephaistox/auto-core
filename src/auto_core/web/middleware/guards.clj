(ns auto-core.web.middleware.guards
  "What every request to a site goes through before its pages: what no page of it sends is refused, and every answer says to the
  browser what it may do. Each refusal is a security event, given to `event!`, `(fn [kind request detail])`, that of
  [[auto-core.web.ops.security-events/event!]] on the tracker of the site."
  (:require
   [auto-core.log    :as core-log]
   [auto-core.schema :as core-schema]
   [clojure.string   :as str]))

(defn- text
  [status body]
  {:status status
   :headers {"Content-Type" "text/plain; charset=utf-8"
             "Cache-Control" "no-store"}
   :body body})

;; ********************************************************************************
;; *** What the browser may do
;; ********************************************************************************

(def unused-features
  "What a browser offers and that no site of the organization uses unless it says so (socle:REQ-SWB-013)."
  ["accelerometer"
   "autoplay"
   "bluetooth"
   "camera"
   "captured-surface-control"
   "clipboard-read"
   "clipboard-write"
   "compute-pressure"
   "deferred-fetch"
   "digital-credentials-create"
   "digital-credentials-get"
   "display-capture"
   "encrypted-media"
   "fullscreen"
   "gamepad"
   "geolocation"
   "gyroscope"
   "hid"
   "identity-credentials-get"
   "idle-detection"
   "keyboard-map"
   "language-detector"
   "language-model"
   "local-fonts"
   "local-network"
   "local-network-access"
   "loopback-network"
   "magnetometer"
   "microphone"
   "midi"
   "on-device-speech-recognition"
   "otp-credentials"
   "payment"
   "picture-in-picture"
   "private-state-token-issuance"
   "private-state-token-redemption"
   "publickey-credentials-create"
   "publickey-credentials-get"
   "screen-wake-lock"
   "serial"
   "speaker-selection"
   "storage-access"
   "summarizer"
   "sync-xhr"
   "translator"
   "usb"
   "web-app-installation"
   "window-management"
   "xr-spatial-tracking"])

(defn content-security-policy
  "The policy of a site that uses only its own files, writes nothing in the page and is in no frame, its violations being sent to
  `report-path` (socle:REQ-JRW-002). `form-actions` are the other sites its forms may lead to: a browser checks where the
  answer of a form redirects too."
  [report-path & form-actions]
  (str/join "; "
            ["default-src 'none'"
             "script-src 'self'"
             "style-src 'self'"
             "img-src 'self'"
             "font-src 'self'"
             "connect-src 'self'"
             "manifest-src 'self'"
             "base-uri 'none'"
             (str/join " " (cons "form-action 'self'" form-actions))
             "frame-ancestors 'none'"
             (str "report-uri " report-path)
             "report-to csp"]))

(defn security-headers
  "The headers of every answer, for the `policy` of [[content-security-policy]], or another, whose violations are sent to
  `report-path`; `used` are the features among [[unused-features]] the site needs, left as the browser has them. A browser
  ignores the HSTS header of a page read without HTTPS, in development then."
  [policy report-path & used]
  {"Content-Security-Policy" policy
   "Reporting-Endpoints" (str "csp=\"" report-path "\"")
   "Strict-Transport-Security" "max-age=31536000"
   "X-Content-Type-Options" "nosniff"
   "X-Frame-Options" "DENY"
   "Referrer-Policy" "strict-origin"
   "Permissions-Policy" (str/join ", " (map #(str % "=()") (remove (set used) unused-features)))})

(defn wrap-headers
  "`handler`, each of its answers having the `headers`."
  [handler headers]
  (core-schema/validated [:map-of :string :string] headers "Headers of every answer are invalid")
  (fn [request]
    (some-> (handler request)
            (update :headers merge headers))))

;; ********************************************************************************
;; *** What is refused
;; ********************************************************************************

(def ^:private reads "The methods that change nothing." #{:get :head :options})

(defn- write? [request] (not (reads (:request-method request))))

(defn- wrap-refuse-write
  "`handler`, a write `refused?` being an event of `kind` and answered `response`."
  [handler event! refused? kind detail response]
  (core-schema/validated ifn? event! "The function recording a security event is invalid")
  (fn [request]
    (if (and (write? request) (refused? request))
      (do (event! kind request detail) response)
      (handler request))))

(defn wrap-refuse-plain-http-writes
  "A write the host's proxy received without HTTPS is refused (socle:REQ-SEC-002); a read, the proxy redirects."
  [handler event!]
  (wrap-refuse-write handler
                     event!
                     #(= "http" (get-in % [:headers "x-forwarded-proto"]))
                     :plain-http-write
                     nil
                     (text 403 "HTTPS required")))

(defn cross-site?
  "Whether another site made the browser send `request`: `Sec-Fetch-Site` says it, else `Origin`. A client that sends neither
  is no browser."
  [{:keys [headers]}]
  (let [{:strs [sec-fetch-site origin host]} headers]
    (cond
      sec-fetch-site (= "cross-site" sec-fetch-site)
      origin (not= (str/replace origin #"^[a-z]+://" "") host)
      :else false)))

(defn wrap-refuse-cross-site-writes
  "A write another site made the browser send is refused (socle:REQ-SWB-016)."
  [handler event!]
  (wrap-refuse-write handler
                     event!
                     cross-site?
                     :cross-site-write
                     nil
                     (text 403 "Cross-site request refused")))

(defn wrap-refuse-write-query
  "No write takes a parameter in its address: one that has some is refused, where a read ignores them (socle:REQ-SEC-004)."
  [handler event!]
  (wrap-refuse-write handler
                     event!
                     (comp seq :query-string)
                     :invalid-input
                     "query"
                     (text 400 "Unexpected parameter")))

(defn wrap-canonical-host
  "A read sent to one of the `aliases`, the other names of the site, is redirected to the same address on `host`, unless it holds
  a character a redirection must not copy: `not-found`, a handler, answers it (socle:REQ-LAN-005)."
  [handler
   {:keys [host aliases not-found]
    :as opts}]
  (core-schema/validated [:map [:host :string] [:aliases [:set :string]] [:not-found ifn?]]
                         opts
                         "Options of wrap-canonical-host are invalid")
  (fn [{:keys [uri query-string headers]
        :as request}]
    (if (and (not (write? request))
             (aliases (str/replace (str/lower-case (get headers "host" "")) #":\d+$" "")))
      (if (and (re-matches #"/(?:[A-Za-z0-9._-]+/?)*" uri)
               (re-matches #"[A-Za-z0-9._~&=%+-]*" (or query-string "")))
        {:status 301
         :headers {"Location"
                   (str "https://" host uri (when (seq query-string) (str "?" query-string)))}}
        (not-found request))
      (handler request))))

(defn wrap-bounded-headers
  "Headers of more than `max-chars` in all are answered 431: a server bounds each line, not always their sum."
  [handler max-chars]
  (core-schema/validated pos-int? max-chars "The longest headers are invalid")
  (fn [request]
    (if (< max-chars (reduce-kv (fn [n k v] (+ n (count k) (count (str v)))) 0 (:headers request)))
      (text 431 "Request headers too large")
      (handler request))))

(defn wrap-timeout
  "A request longer than `timeout-ms` is interrupted and answered 503, to be tried again after `retry-after-s`."
  [handler
   {:keys [timeout-ms retry-after-s]
    :as opts}]
  (core-schema/validated [:map [:timeout-ms pos-int?] [:retry-after-s pos-int?]]
                         opts
                         "Options of wrap-timeout are invalid")
  (fn [request]
    (let [work (future (handler request))
          response (deref work timeout-ms ::late)]
      (if (= ::late response)
        (do (future-cancel work)
            (core-log/error (str "Request interrupted after " timeout-ms " ms"))
            (assoc-in (text 503 "The server took too long to answer")
             [:headers "Retry-After"]
             (str retry-after-s)))
        response))))
