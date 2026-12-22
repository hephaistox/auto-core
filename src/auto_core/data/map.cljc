(ns auto-core.data.map "Map datastructure utility functions")

;; ********************************************************************************
;; Nested maps manipulation
;; ********************************************************************************

(defn deep-merge
  "Deep merge nested maps: when a key has a map in two of them, both are merged recursively; for any other value, `nil`
  included, the one of the last map is kept. A `nil` given in place of a map counts as an empty map."
  [& maps]
  (apply merge-with (fn [a b] (if (and (map? a) (map? b)) (deep-merge a b) b)) maps))

(defn add-ids
  "For `mm` a map of map, turns `{:foo {}}` to `{:foo {:id :foo}}` so they key of the outer map is found in the inner one."
  ([mm] (add-ids mm :id))
  ([mm id-kw] (into {} (mapv (fn [[k v]] [k (assoc v id-kw k)]) mm))))

;; ********************************************************************************
;; Various
;; ********************************************************************************

(defn remove-nil-vals
  "Remove nil values"
  [m]
  (->> m
       (keep (fn [[k v]] (when-not (nil? v) [k v])))
       (into {})))

(defn map-difference
  [m1 m2]
  (loop [m (transient {})
         ks (concat (keys m1) (keys m2))]
    (if-let [k (first ks)]
      (let [e1 (find m1 k)
            e2 (find m2 k)]
        (cond
          (and e1 e2 (not= (e1 1) (e2 1))) (recur (assoc! m k (e1 1)) (next ks))
          (not e1) (recur (assoc! m k (e2 1)) (next ks))
          (not e2) (recur (assoc! m k (e1 1)) (next ks))
          :else (recur m (next ks))))
      (persistent! m))))


;; ********************************************************************************
;; When keys are integers
;; ********************************************************************************

(defn get-key-or-before
  "Returns the key `n` if it exists in the sorted-map, the last key before it otherwise, `nil` if there is none.

  In logarithmic time: the keys of the map are not scanned.

  Params:
  * `m` the sorted map
  * `n`"
  [m n]
  (ffirst (rsubseq m <= n)))

(defn get-key-or-after
  "Returns the key `n` if it exists in the sorted-map, the first key after it otherwise, `nil` if there is none.

  In logarithmic time: the keys of the map are not scanned.

  Params:
  * `m` the sorted map
  * `n`"
  [m n]
  (ffirst (subseq m >= n)))
