(ns auto-core.data.priority-map
  "Immutable priority map, in clojure and clojurescript: each key has a priority, the map is always sorted by priority
  and accessed by key.

  E.g. a queue of events or candidates that are scheduled, rescheduled, cancelled by key, and whose minimum is read,
  without sorting again at each operation.

  * `assoc` (adds a key or changes its priority), `dissoc` (removes a key), `peek` and `pop` (the minimum) are in
  `O(log n)`; `priority`, `contains?`, `count` and `empty?` in `O(1)`.
  * Priorities are any values the comparator can compare, composite ones (vectors) included. `compare` by default,
  `priority-map-by` takes another one.
  * At equal priority, keys come in the order their priority was set: first in, first out.

  A priority map is a plain map, to be used only through the functions of this namespace.

  Implementation: a sorted map from `[priority order]` to key, `order` being a counter increased at each priority
  change, so entries of equal priority are sorted by `order`; and a map from key to its `[priority order]`.

  Performance, see `auto-core.data.priority-map-bench`: rescheduling one key, then reading the minimum, against a
  vector sorted again at each operation (mean time per operation, criterium, JDK 21, Linux amd64, 4 cores, 2027-01-01):

  | size | priority map | sorted vector | gain     |
  |------|--------------|---------------|----------|
  | 10^3 | 1.1 µs       | 129.1 µs      | x117     |
  | 10^5 | 2.1 µs       | 25.9 ms       | x12 506  |
  | 10^6 | 2.0 µs       | 375.4 ms      | x189 438 |"
  (:refer-clojure :exclude [assoc contains? count dissoc empty? peek pop seq]))

(defn- entry-comparator
  "Compares `[priority order]` entries with `cmp` on priorities, then on `order`."
  [cmp]
  (fn [[p1 o1] [p2 o2]] (let [c (cmp p1 p2)] (if (zero? c) (compare o1 o2) c))))

(declare assoc)

(defn priority-map-by
  "An empty priority map whose priorities are compared with `cmp`, a comparator as `compare`. `kps` are optional keys
  and priorities, as `k1 p1 k2 p2`, added in that order."
  [cmp & kps]
  (when (odd? (clojure.core/count kps))
    (throw (ex-info "A priority map is built with keys and priorities, in pairs" {:kps kps})))
  (reduce (fn [pm [k p]] (assoc pm k p))
          {:cmp cmp
           :by-entry (sorted-map-by (entry-comparator cmp))
           :by-key {}
           :order 0}
          (partition 2 kps)))

(defn priority-map
  "A priority map whose priorities are compared with `compare`. `kps` are optional keys and priorities, as
  `k1 p1 k2 p2`, added in that order."
  [& kps]
  (apply priority-map-by compare kps))

(defn assoc
  "Sets the priority of `k` to `p`, adding `k` if it is not in `pm`. A key whose priority changes goes after the keys
  of equal priority; setting the priority it already has changes nothing."
  [{:keys [by-key order]
    :as pm}
   k
   p]
  (let [old-entry (get by-key k)]
    (if (and old-entry (= p (first old-entry)))
      pm
      (let [entry [p order]]
        (-> pm
            (update :by-entry
                    #(clojure.core/assoc (cond-> %
                                           old-entry (clojure.core/dissoc old-entry))
                                         entry
                                         k))
            (update :by-key clojure.core/assoc k entry)
            (update :order inc))))))

(defn dissoc
  "Removes `k` from `pm`, if it is there."
  [{:keys [by-key]
    :as pm}
   k]
  (if-let [entry (get by-key k)]
    (-> pm
        (update :by-entry clojure.core/dissoc entry)
        (update :by-key clojure.core/dissoc k))
    pm))

(defn peek
  "The key of lowest priority and its priority, as `[k p]`; `nil` when `pm` is empty."
  [pm]
  (when-let [[[p _] k] (first (:by-entry pm))] [k p]))

(defn pop
  "`pm` without its key of lowest priority; `pm` itself when it is empty."
  [pm]
  (if-let [[k _] (peek pm)]
    (dissoc pm k)
    pm))

(defn priority
  "The priority of `k`, `nil` if `k` is not in `pm`."
  [pm k]
  (first (get-in pm [:by-key k])))

(defn contains? "Is `k` in `pm`?" [pm k] (clojure.core/contains? (:by-key pm) k))

(defn count "Number of keys in `pm`." [pm] (clojure.core/count (:by-key pm)))

(defn empty? "Has `pm` no key?" [pm] (zero? (count pm)))

(defn seq
  "The `[k p]` of `pm`, sorted by priority, then in the order their priority was set; `nil` when `pm` is empty."
  [pm]
  (clojure.core/seq (map (fn [[[p _] k]] [k p]) (:by-entry pm))))
