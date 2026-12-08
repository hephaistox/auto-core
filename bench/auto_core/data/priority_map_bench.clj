(ns auto-core.data.priority-map-bench
  "Benchmark of `auto-core.data.priority-map` against a vector sorted again at each operation.

  Run with `clojure -M:bench`; `clojure -M:bench 1000 100000` for some sizes only.
  * `clojure -M:bench check` is the guard run by the CI: it fails when the gain at `check-size` keys falls under
  `check-min-gain`. Only the ratio is checked, measured on the same machine: absolute times vary on shared runners.
  * `clojure -M:bench update` runs the whole benchmark and writes its results in the docstring of
  `auto-core.data.priority-map`; the monthly « Benchmark » workflow proposes them.

  For each size `n`, the structure holds `n` keys of random priorities. The measured operation is a rescheduling:
  setting a new priority to a key, then reading the minimum. The naive version replaces the key in the vector and sorts
  it again."
  (:require
   [auto-core.data.priority-map :as pm]
   [clojure.string              :as str]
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

(def sizes "Sizes of the whole benchmark." [1000 100000 1000000])

(def check-size "Size of the CI guard." 100000)

(def check-min-gain
  "Minimal gain at `check-size` keys; far under the measured one, so the noise of a shared runner doesn't fail it."
  100)

(def priority-map-file
  "Where the results are documented."
  "src/cljc/auto_core/data/priority_map.cljc")

(defn- format-size [n] (str "10^" (Math/round (Math/log10 n))))

(defn- format-gain
  [gain]
  (->> (format "%.0f" gain)
       reverse
       (partition-all 3)
       (map (comp (partial apply str) reverse))
       reverse
       (interpose " ")
       (apply str "x")))

(defn table
  "The markdown table of `results`, each line indented by `indent`."
  [results indent]
  (let [rows (concat [["size" "priority map" "sorted vector" "gain"]]
                     (map
                      (fn [{:keys [n priority-map sorted-vector gain]}] [(format-size n)
                                                                         (format-ns priority-map)
                                                                         (format-ns sorted-vector)
                                                                         (format-gain gain)])
                      results))
        widths (apply map (fn [& cells] (apply max (map count cells))) rows)
        line (fn [cells]
               (str indent
                    "| "
                    (apply str (interpose " | " (map #(format (str "%-" %2 "s") %1) cells widths)))
                    " |"))]
    (->> (concat [(line (first rows))
                  (str indent
                       "|"
                       (apply str (interpose "|" (map #(apply str (repeat (+ 2 %) "-")) widths)))
                       "|")]
                 (map line (rest rows)))
         (interpose "\n")
         (apply str))))

(defn- context
  []
  (format "criterium, JDK %s, %s %s, %d cores, %s"
          (System/getProperty "java.specification.version")
          (System/getProperty "os.name")
          (System/getProperty "os.arch")
          (.availableProcessors (Runtime/getRuntime))
          (java.time.LocalDate/now)))

(defn update-docstring
  "`content`, the source of the priority map, with `results` in place of the documented ones, measured in `context`."
  [content context results]
  (let [re #"\(mean time per operation, ([^)]*)\):\n\n(  \|[^\n]*\n)*  \|[^\n\"]*"]
    (when-not (re-find re content)
      (throw (ex-info "No benchmark table found in the docstring" {:file priority-map-file})))
    (str/replace-first content
                       re
                       (str/re-quote-replacement (str "(mean time per operation, " context
                                                      "):\n\n" (table results "  "))))))

(defn check
  "Exit code 0 when the gain at `check-size` keys is at least `check-min-gain`, 1 otherwise."
  []
  (let [{:keys [gain]
         :as result}
        (bench check-size)]
    (println (table [result] ""))
    (if (>= gain check-min-gain)
      (do (println (format "Gain %s at %s keys, at least x%d expected: ok"
                           (format-gain gain)
                           check-size
                           check-min-gain))
          0)
      (do (println (format "Gain %s at %s keys, under x%d: the priority map has regressed"
                           (format-gain gain)
                           check-size
                           check-min-gain))
          1))))

(defn -main
  [& args]
  (let [exit-code (case (first args)
                    "check" (check)
                    "update" (do (->> (map bench sizes)
                                      (update-docstring (slurp priority-map-file) (context))
                                      (spit priority-map-file))
                                 (println "Results written in" priority-map-file)
                                 0)
                    (do (println (table (map bench (if (seq args) (map parse-long args) sizes)) ""))
                        0))]
    (shutdown-agents)
    (System/exit exit-code)))
