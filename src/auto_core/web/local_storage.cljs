(ns auto-core.web.local-storage
  "Provide data persistance in local storage for clojurescript: as JSON, which another program can read, or as EDN, which
  gives any clojure value back as it was."
  (:require
   [cljs.reader :as reader]))

(defn set-ls!
  "Set `key` in browser's localStorage to `val`, written as JSON. The keys of its maps are written with their
  namespace, `:user/theme` as `user/theme`, so [[get-ls]] reads them back; a keyword that is a value is read back as a
  text, JSON having none."
  [key val]
  (.setItem js/localStorage
            key
            (js/JSON.stringify (clj->js val :keyword-fn (fn [k] (subs (str k) 1))))))

(defn- read-json
  "The data of `x`, parsed from JSON, the keys of its maps as keywords. Not `js->clj`: compiled, it takes for one of its
  own types an object whose key is the short name the compiler gave to a mark of these types, `{\"v\": -1}` for instance,
  and fails."
  [x]
  (cond
    (array? x) (mapv read-json x)
    (and (some? x) (identical? "object" (js* "typeof ~{}" x)))
    (into {} (map (fn [k] [(keyword k) (read-json (unchecked-get x k))])) (js-keys x))
    :else x))

(defn get-ls
  "Returns value of `key` from browser's localStorage."
  [key]
  (some-> (.getItem js/localStorage key)
          (js/JSON.parse)
          read-json))

(defn remove-item!
  "Remove the browser's localStorage value for the given `key`"
  [key]
  (.removeItem (.-localStorage js/window) key))

(defn keep-edn!
  "Keeps the clojure `value` under `key` for the next visits, as EDN: its keywords stay keywords, where [[set-ls!]] makes
  texts of them. Nothing is kept, and nothing fails, when the browser refuses its storage: private browsing, blocked
  cookies, no room left."
  [key value]
  (try (.setItem js/localStorage key (pr-str value)) (catch :default _ nil)))

(defn kept-edn
  "The value [[keep-edn!]] kept under `key`; `nil` when there is none, when it is not EDN, or when the browser refuses its
  storage."
  [key]
  (try (some-> (.getItem js/localStorage key)
               reader/read-string)
       (catch :default _ nil)))

(comment
  (set-ls! "cooc"
           {:a 12
            :b "foo"})
  (get-ls "cooc")
  ;
)
