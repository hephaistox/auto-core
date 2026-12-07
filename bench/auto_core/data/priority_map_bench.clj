(ns auto-core.data.priority-map-bench
  "Benchmark of `auto-core.data.priority-map` against a vector sorted again at each operation.

  Run with `clojure -M:bench`; `clojure -M:bench 1000 100000` for some sizes only.

  For each size `n`, the structure holds `n` keys of random priorities. The measured operation is a rescheduling:
  setting a new priority to a key, then reading the minimum. The naive version replaces the key in the vector and sorts
  it again."
  (:require
   [auto-core.data.priority-map :as pm]
   [criterium.core              :as crit]))

(defn- naive-reschedule
  "Rescheduling in a vector of `[k p]` sorted by priority: the key is replaced, the vector sorted again."
  [v k p]
  (let [v (->> v
               (filterv #(not= k (first %)))
               (cons [k p])
               (sort-by second)
               vec)]
    [v (first v)]))

(defn- pm-reschedule [m k p] (let [m (pm/assoc m k p)] [m (pm/peek m)]))

(defn- mean-ns
  [f]
  (-> (crit/quick-benchmark* f {})
      :mean
      first
      (* 1e9)))

(defn- format-ns
  [t]
  (cond
    (< t 1e3) (format "%.0f ns" t)
    (< t 1e6) (format "%.1f µs" (/ t 1e3))
    (< t 1e9) (format "%.1f ms" (/ t 1e6))
    :else (format "%.2f s" (/ t 1e9))))

(defn bench
  "Mean time of a rescheduling for `n` keys, for the priority map and the sorted vector."
  [n]
  (let [rnd (java.util.Random. 42)
        kps (vec (for [k (range n)] [k (.nextInt rnd n)]))
        m (reduce (fn [m [k p]] (pm/assoc m k p)) (pm/priority-map) kps)
        v (vec (sort-by second kps))
        k (quot n 2)
        p (.nextInt rnd n)
        pm-ns (mean-ns #(pm-reschedule m k p))
        naive-ns (mean-ns #(naive-reschedule v k p))]
    {:n n
     :priority-map pm-ns
     :sorted-vector naive-ns
     :gain (/ naive-ns pm-ns)}))

(defn -main
  [& sizes]
  (println "| size | priority map | sorted vector | gain |")
  (println "|------|--------------|---------------|------|")
  (doseq [n (if (seq sizes) (map parse-long sizes) [1000 100000 1000000])]
    (let [{:keys [priority-map sorted-vector gain]} (bench n)]
      (println (format "| %d | %s | %s | x%.0f |"
                       n
                       (format-ns priority-map)
                       (format-ns sorted-vector)
                       gain))))
  (shutdown-agents))
