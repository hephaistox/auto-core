(ns auto-core.properties-test
  "Tests by property, on generated inputs, of the requirements whose statement holds for any input and of the round
  trips of the code (socle:REQ-STR-001). The priority map has its own, in `auto-core.data.priority-map-test`."
  (:require
   [auto-core.data.fixed-size-queue           :as fsq]
   [auto-core.data.map                        :as core-map]
   [auto-core.data.sequence                   :as core-sequence]
   [auto-core.i18n.language                   :as core-language]
   [auto-core.i18n.missing-translation-report :as core-report]
   [auto-core.log.mask                        :as log-mask]
   [auto-core.schema                          :as core-schema]
   [auto-core.string                          :as core-string]
   [auto-core.string.format                   :as core-format]
   [auto-core.string.regexp                   :as core-regexp]
   [auto-core.uuid                            :as core-uuid]
   [clojure.string                            :as str]
   [clojure.test.check.clojure-test           :refer [defspec]]
   [clojure.test.check.generators             :as gen]
   [clojure.test.check.properties             :as prop]))

;; ********************************************************************************
;; Generators
;; ********************************************************************************

(def gen-key "A few keys, so maps share some." (gen/elements [:a :b :c :d :e]))

(def gen-leaf
  "A value that is not a map, nor nil."
  (gen/one-of [gen/small-integer gen/string-alphanumeric gen/boolean]))

(def gen-nested-map
  "Maps nested on a few levels, some of whose leaves are nil."
  (gen/recursive-gen (fn [inner] (gen/map gen-key inner {:max-elements 4}))
                     (gen/map gen-key (gen/one-of [(gen/return nil) gen-leaf]) {:max-elements 4})))

(def gen-data
  "Data nested in maps, vectors and sets."
  (gen/recursive-gen (fn [inner]
                       (gen/one-of [(gen/map gen-key inner {:max-elements 4})
                                    (gen/vector inner 0 4)
                                    (gen/set inner {:max-elements 4})]))
                     (gen/one-of [gen-leaf gen-key])))

(defn- all-maps "Every map in `data`, at any depth." [data] (filter map? (tree-seq coll? seq data)))

;; ********************************************************************************
;; Maps (REQ-DON-001 to REQ-DON-005)
;; ********************************************************************************

(defn- naive-deep-merge
  "REQ-DON-001 as stated: maps merged recursively, the last value kept for any other."
  [a b]
  (reduce-kv (fn [m k bv]
               (let [av (get m k)]
                 (assoc m k (if (and (map? av) (map? bv)) (naive-deep-merge av bv) bv))))
             a
             b))

(defspec deep-merge-test
         200
         (prop/for-all [a gen-nested-map b gen-nested-map]
                       (= (naive-deep-merge a b) (core-map/deep-merge a b))))

(defspec remove-nil-vals-test
         200
         (prop/for-all [m (gen/map gen-key (gen/one-of [(gen/return nil) gen-leaf]))]
                       (= (into {} (remove (comp nil? val) m)) (core-map/remove-nil-vals m))))

(defspec map-difference-test
         200
         (prop/for-all
          [m1 (gen/map gen-key gen/small-integer) m2 (gen/map gen-key gen/small-integer)]
          (= (merge (apply dissoc m2 (keys m1))
                    (into {} (remove (fn [[k v]] (= (find m2 k) [k v])) m1)))
             (core-map/map-difference m1 m2))))

(defspec get-key-or-before-test
         200
         (prop/for-all [ks (gen/vector gen/small-integer) n gen/small-integer]
                       (= (some->> (filter #(<= % n) ks)
                                   seq
                                   (apply max))
                          (core-map/get-key-or-before (into (sorted-map) (map vector ks ks)) n))))

(defspec get-key-or-after-test
         200
         (prop/for-all [ks (gen/vector gen/small-integer) n gen/small-integer]
                       (= (some->> (filter #(>= % n) ks)
                                   seq
                                   (apply min))
                          (core-map/get-key-or-after (into (sorted-map) (map vector ks ks)) n))))

;; ********************************************************************************
;; Sequences (REQ-DON-006)
;; ********************************************************************************

(defspec position-in-a-sequence-test
         200
         (prop/for-all [v (gen/vector (gen/choose 0 5)) x (gen/choose 0 5)]
                       (let [expected (first (keep-indexed #(when (= x %2) %1) v))]
                         (and (= expected (core-sequence/idx-of v x))
                              (= expected (core-sequence/idx-of-pred v #(= x %)))
                              (= expected (core-sequence/index-of v #(= x %)))))))

;; ********************************************************************************
;; Fixed size queue (REQ-DON-007, REQ-DON-008)
;; ********************************************************************************

(defspec fixed-size-queue-keeps-the-last-values-in-order-test
         200
         (prop/for-all [size (gen/choose 1 6) xs (gen/vector gen/small-integer)]
                       (let [q (reduce fsq/enqueue (fsq/init size) xs)]
                         (and (<= (count (fsq/content q)) size)
                              (= (vec (take-last size xs)) (fsq/content q))
                              (= (first (take-last size xs)) (fsq/peek q))))))

;; ********************************************************************************
;; Texts (REQ-TXT-001 to REQ-TXT-004)
;; ********************************************************************************

(defspec limit-length-test
         200
         (prop/for-all
          [s
           gen/string-alphanumeric
           prefix
           gen/string-alphanumeric
           suffix
           gen/string-alphanumeric
           extra
           (gen/choose 0 20)]
          (let [limit (+ (count prefix) (count suffix) (count core-string/ellipsis) extra)
                line (str prefix s suffix)
                res (core-string/limit-length s limit prefix suffix identity)]
            (if (<= (count line) limit)
              (= line res)
              (and (= limit (count res))
                   (= prefix (subs res 0 (count prefix)))
                   (= (str core-string/ellipsis suffix)
                      (subs res (- (count res) (count core-string/ellipsis) (count suffix)))))))))

(def gen-format-piece
  "A piece of a format, with its argument if it takes one, and the text both platforms should write for it."
  (gen/one-of
   [(gen/fmap (fn [s]
                {:fmt s
                 :text s})
              gen/string-alphanumeric)
    (gen/return {:fmt "%%"
                 :text "%"})
    (gen/fmap (fn [n]
                {:fmt "%d"
                 :args [n]
                 :text (str n)})
              (gen/large-integer* {:min -1000000000
                                   :max 1000000000}))
    (gen/fmap (fn [x]
                {:fmt "%s"
                 :args [x]
                 :text (str x)})
              (gen/one-of [gen/string-ascii gen-data]))]))

(defspec format-is-the-same-on-every-platform-test
         200
         (prop/for-all [pieces (gen/vector gen-format-piece)]
                       (=
                        (str/join (map :text pieces))
                        (apply core-format/f (str/join (map :fmt pieces)) (mapcat :args pieces)))))

(def gen-re-piece
  "A piece of a regular expression, a string or a regular expression, with a text it matches."
  (gen/let [[fragment matched]
            (gen/one-of
             [(gen/fmap (fn [s] [s s]) (gen/not-empty gen/string-alphanumeric))
              (gen/elements
               [["[0-9]+" "42"] ["(?:ab|cd)" "cd"] ["\\." "."] ["a/b" "a/b"] ["x?" ""]])])
            re? gen/boolean]
    {:piece (if re? (re-pattern fragment) fragment)
     :fragment fragment
     :matched matched}))

(defspec assemble-re-test
         200
         (prop/for-all [pieces (gen/not-empty (gen/vector gen-re-piece))]
                       (let [res (apply core-regexp/assemble-re (map :piece pieces))]
                         (and (= (core-regexp/stringify (re-pattern (str/join (map :fragment
                                                                                   pieces))))
                                 (core-regexp/stringify res))
                              (some? (re-matches res (str/join (map :matched pieces))))))))

(defspec full-sentence-re-test
         200
         (prop/for-all [pieces
                        (gen/not-empty (gen/vector gen-re-piece))
                        before
                        gen/string-alphanumeric
                        after
                        gen/string-alphanumeric]
                       (let [matched (str/join (map :matched pieces))
                             res (core-regexp/full-sentence-re (apply core-regexp/assemble-re
                                                                      (map :piece pieces)))]
                         (and (some? (re-find res matched))
                              (nil? (re-find res (str before "\n" matched)))
                              (nil? (re-find res (str matched "\n" after)))))))

;; ********************************************************************************
;; Translation (REQ-TRD-006, REQ-TRD-007)
;; ********************************************************************************

(def gen-languages
  "Languages of an application, some of them being base ones."
  (gen/map (gen/elements [:fr :en :pl :de :es])
           (gen/map (gen/elements [:ui-text :desc :flag]) gen/string-alphanumeric {:max-elements 3})
           {:max-elements 4}))

(defspec languages-of-an-application-test
         200
         (prop/for-all [declared (gen/vector gen-languages 0 3)]
                       (let [base (core-language/languages core-language/core-languages)
                             expected (apply merge-with merge base declared)
                             res (apply core-language/make-automaton-core-languages declared)]
                         (=
                          (into {} (map (fn [[id language]] [id (assoc language :id id)])) expected)
                          (core-language/languages res)))))

(defspec missing-translations-test
         200
         (prop/for-all
          [dictionary
           (gen/map (gen/elements [:fr :en :pl])
                    (gen/map gen-key gen/string-alphanumeric {:max-elements 4})
                    {:max-elements 3})
           expected
           (gen/set (gen/elements [:fr :en :pl]) {:max-elements 3})
           excluded
           (gen/set gen-key {:max-elements 3})]
          (= (into {}
                   (for [k [:a :b :c :d :e]
                         :let [translated (set (filter #(contains? (get dictionary %) k) expected))]
                         :when (and (seq translated)
                                    (not= translated expected)
                                    (not (contains? excluded k)))]
                     [k translated]))
             (into {} (core-report/key-with-missing-languages dictionary expected excluded)))))

;; ********************************************************************************
;; Sensitive data masked (REQ-LOG-017)
;; ********************************************************************************

(defspec mask-hides-every-sensitive-value-test
         200
         (prop/for-all
          [data gen-data ks (gen/set gen-key)]
          (let [masked (log-mask/mask ks data)]
            (and (every?
                  (fn [m] (every? (fn [[k v]] (or (not (contains? ks k)) (= log-mask/masked v))) m))
                  (all-maps masked))
                 (= masked (log-mask/mask ks masked))))))

;; ********************************************************************************
;; Conversion without loss (REQ-SCH-008), a round trip
;; ********************************************************************************

(defspec coerce-round-trip-test
         200
         (prop/for-all [n
                        (gen/large-integer* {:min -1000000000
                                             :max 1000000000})
                        tail
                        (gen/not-empty (gen/fmap str/join (gen/vector gen/char-alpha)))]
                       (and (= {:data n} (core-schema/coerce :int (str n)))
                            (contains? (core-schema/coerce :int (str n tail)) :error))))

;; ********************************************************************************
;; Identifiers (REQ-IDT-001, REQ-IDT-003)
;; ********************************************************************************

(defspec identifiers-test
         50
         (prop/for-all [n (gen/choose 2 50)]
                       (let [chronological (repeatedly n core-uuid/time-based-uuid)
                             unguessable (repeatedly n core-uuid/unguessable)]
                         (and (= (map str chronological) (sort (map str chronological)))
                              (apply distinct? chronological)
                              (apply distinct? unguessable)))))
