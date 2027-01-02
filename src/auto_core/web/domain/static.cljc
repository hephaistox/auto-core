(ns auto-core.web.domain.static
  "The texts of the static files of a site: its style sheets without what no page needs, and the addresses that carry the
  hash of a content. No technology here: the files are read, hashed and served in `auto-core.web.static`."
  (:require
   [clojure.string :as str]))

(defn compact
  "The style sheet `css` without its comments and its layout, which no page needs (socle:REQ-SOB-004)."
  [css]
  (-> css
      (str/replace #"/\*[\s\S]*?\*/[ \t\n\u000b\f\r]*" "")
      (str/replace #"[ \t\n\u000b\f\r]+" " ")
      (str/replace #" ?([{};,]) ?" "$1")
      (str/replace ";}" "}")))

(defn fingerprinted
  "The address of the file `path` of `files`, `{address {:hash hash}}`, that carries its hash; `path` itself when it is not
  one."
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
