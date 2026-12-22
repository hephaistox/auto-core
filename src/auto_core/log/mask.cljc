(ns auto-core.log.mask
  "Masks the values of sensitive keys in what is written to the logs, so a leaked log reveals no secret nor personal
  data.

  The application declares its sensitive keys with `declare-sensitive-keys!`. Each log destination masks the messages
  it writes: at any depth of maps, vectors, lists and sets, and in the data of an `ex-info` and of its causes. A key is
  sensitive when it is equal to a declared one: `:password` does not cover `:user/password`."
  (:refer-clojure :exclude [mask])
  (:require
   [auto-core.schema :as core-schema]
   [clojure.walk     :as walk]))

(def masked "The value written in place of a sensitive one." "***")

(defonce ^:private sensitive-keys (atom #{}))

(defn- validated-keys
  "`ks`, a set or a sequence of keys, as a set; throws otherwise."
  [ks]
  (set
   (core-schema/validated [:or [:set :any] [:sequential :any]] ks "Sensitive keys are invalid")))

(defn declare-sensitive-keys!
  "Adds the keys of `ks`, a set or a sequence, to the sensitive keys, whose values are masked in the logs."
  [ks]
  (swap! sensitive-keys into (validated-keys ks)))

(defn reset-sensitive-keys!
  "Replaces the sensitive keys by `ks`, a set or a sequence."
  [ks]
  (reset! sensitive-keys (validated-keys ks)))

(defn mask
  "`data` where the value of each key of `ks` is replaced by `masked`, at any depth, `ex-info` data and causes included.
  `ks` defaults to the declared sensitive keys."
  ([data] (mask @sensitive-keys data))
  ([ks data]
   (if (empty? ks)
     data
     (walk/prewalk (fn [x]
                     (cond
                       (map? x)
                       (reduce-kv (fn [m k _] (if (contains? ks k) (assoc m k masked) m)) x x)
                       (ex-data x) (ex-info (ex-message x)
                                            (mask ks (ex-data x))
                                            (some->> (ex-cause x)
                                                     (mask ks)))
                       :else x))
                   data))))

(defn mask-all "Each element of `message`, masked." [message] (map mask message))
