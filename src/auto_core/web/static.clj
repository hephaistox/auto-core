(ns auto-core.web.static
  "The static files of a site, and what every body served is made of: its bytes, their gzipped form, a hash of its content.

  Only the files the site lists are served (socle:REQ-SWB-014). Its pages cite each by a name carrying a hash of its content,
  `/css/site.34f0a84f.css`, see [[with-fingerprints]]: kept a year by the browser, and replaced as soon as it changes
  (socle:REQ-SOB-006, socle:REQ-DEP-001). Its plain name is served too, checked again at each use."
  (:require
   [auto-core.schema :as core-schema]
   [clojure.java.io  :as io]
   [clojure.string   :as str])
  (:import (java.io ByteArrayOutputStream)
           (java.security MessageDigest)
           (java.util.zip GZIPOutputStream)))

(def content-types
  "The content type of a file, by its extension."
  {"css" "text/css; charset=utf-8"
   "ico" "image/x-icon"
   "jpg" "image/jpeg"
   "js" "text/javascript; charset=utf-8"
   "png" "image/png"
   "svg" "image/svg+xml"
   "webmanifest" "application/manifest+json"
   "webp" "image/webp"
   "woff2" "font/woff2"})

(defn- gzip
  ^bytes [^bytes data]
  (let [out (ByteArrayOutputStream.)]
    (with-open [z (GZIPOutputStream. out)] (.write z data))
    (.toByteArray out)))

(defn- content-hash
  "First 8 hex digits of the SHA-256 of `data`."
  [^bytes data]
  (->> (.digest (MessageDigest/getInstance "SHA-256") data)
       (take 4)
       (map #(format "%02x" (bit-and % 0xff)))
       (apply str)))

(defn body
  "What serving `data` as `content-type` needs: text is gzipped once, here."
  [^bytes data content-type]
  (cond-> {:bytes data
           :content-type content-type
           :hash (content-hash data)}
    (re-find #"^text/|svg|json" content-type) (assoc :gzipped (gzip data))))

(defn respond
  "The response serving `body` to `request`: gzipped when accepted, 304 when the client has it already."
  [{:keys [bytes gzipped content-type hash]} request status cache-control]
  (let [zip? (and gzipped
                  (re-find #"(?i)\bgzip\b" (get-in request [:headers "accept-encoding"] "")))
        etag (str "\"" hash (when zip? "-gz") "\"")
        headers {"Cache-Control" cache-control
                 "ETag" etag
                 "Vary" "Accept-Encoding"}]
    (if (and (= 200 status) (= etag (get-in request [:headers "if-none-match"])))
      {:status 304
       :headers headers}
      {:status status
       :headers (cond-> (assoc headers "Content-Type" content-type)
                  zip? (assoc "Content-Encoding" "gzip"))
       :body (if zip? gzipped bytes)})))

(defn- compact
  "The style sheet `css` without its comments and its layout, which no page needs (socle:REQ-SOB-004)."
  [^bytes css]
  (-> (String. css "UTF-8")
      (str/replace #"(?s)/\*.*?\*/\s*" "")
      (str/replace #"\s+" " ")
      (str/replace #"\s*([{};,])\s*" "$1")
      (str/replace ";}" "}")
      (.getBytes "UTF-8")))

(defn published
  "`{address body}` of the files at `paths`, `/css/site.css`, each read once in the resources under `root`, `public` by
  default. One that is missing, or of a kind [[content-types]] does not know, throws: the site does not start."
  ([paths] (published paths "public"))
  ([paths root]
   (core-schema/validated [:sequential [:re #"^/.+\.[a-z0-9]+$"]]
                          paths
                          "Paths of the published files are invalid")
   (into {}
         (for [path paths
               :let [file (io/resource (str root path))
                     content-type (content-types (last (str/split path #"\.")))]]
           (if (and file content-type)
             [path
              (body (cond-> (with-open [in (io/input-stream file)] (.readAllBytes in))
                      (str/ends-with? path ".css") compact)
                    content-type)]
             (throw (ex-info "A published file is invalid: missing, or of an unknown kind"
                             {:path path})))))))

(defn fingerprinted
  "The address of the file `path` of `files`, see [[published]], that carries its hash; `path` itself when it is not one."
  [files path]
  (if-let [{:keys [hash]} (files path)]
    (str/replace path #"\.([a-z0-9]+)$" (str "." hash ".$1"))
    path))

(defn with-fingerprints
  "`html` where each of the `files` is cited by its fingerprinted address."
  [files html]
  (str/replace html
               #"(href|src)=\"(/[^\"]+)\""
               (fn [[_ k path]] (str k "=\"" (fingerprinted files path) "\""))))

(defn file
  "The response to a request for one of the `files`, nil when its address is not one's. A hash of another version leads to
  the current file: a page loaded just before a deployment still finds its style."
  [files
   {:keys [uri]
    :as request}]
  (let [[_ start hash end] (re-matches #"(.+)\.([0-9a-f]{8})(\.[a-z0-9]+)" uri)
        found (or (files uri) (files (str start end)))]
    (when found
      (respond found
               request
               200
               (if (= hash (:hash found)) "public, max-age=31536000, immutable" "no-cache")))))
