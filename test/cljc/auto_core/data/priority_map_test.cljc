(ns auto-core.data.priority-map-test
  (:require
   [auto-core.data.priority-map     :as sut]
   [clojure.test.check.clojure-test :refer [defspec]]
   [clojure.test.check.generators   :as gen]
   [clojure.test.check.properties   :as prop]
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])))

;; ********************************************************************************
;; Unit tests
;; ********************************************************************************

(deftest priority-map-test
  (testing "Empty priority map"
    (is (sut/empty? (sut/priority-map)))
    (is (zero? (sut/count (sut/priority-map))))
    (is (nil? (sut/peek (sut/priority-map))))
    (is (nil? (sut/seq (sut/priority-map))))
    (is (sut/empty? (sut/pop (sut/priority-map))) "Popping an empty priority map returns it"))
  (testing "Built with keys and priorities, sorted by priority"
    (is (= [[:b 1] [:c 2] [:a 3]] (sut/seq (sut/priority-map :a 3 :b 1 :c 2)))))
  (testing "Keys and priorities go in pairs"
    (is (thrown? #?(:clj Exception
                    :cljs :default)
                 (sut/priority-map :a 1 :b)))))

(deftest assoc-test
  (testing "Adds a key"
    (let [pm (sut/assoc (sut/priority-map :a 3) :b 1)]
      (is (= 2 (sut/count pm)))
      (is (= 1 (sut/priority pm :b)))
      (is (= [:b 1] (sut/peek pm)))))
  (testing "Changes the priority of a key"
    (let [pm (sut/assoc (sut/priority-map :a 3 :b 1) :a 0)]
      (is (= 2 (sut/count pm)))
      (is (= [[:a 0] [:b 1]] (sut/seq pm)))))
  (testing "A key whose priority changes goes after the keys of equal priority"
    (is (= [:b :c :a] (map first (sut/seq (sut/assoc (sut/priority-map :a 1 :b 2 :c 2) :a 2))))))
  (testing "Setting the priority a key already has does not move it"
    (is (= [:a :b :c] (map first (sut/seq (sut/assoc (sut/priority-map :a 2 :b 2 :c 2) :a 2))))))
  (testing "Immutable"
    (let [pm (sut/priority-map :a 1)]
      (sut/assoc pm :b 0)
      (is (= [[:a 1]] (sut/seq pm))))))

(deftest dissoc-test
  (testing "Removes a key"
    (let [pm (sut/dissoc (sut/priority-map :a 3 :b 1) :b)]
      (is (= [[:a 3]] (sut/seq pm)))
      (is (not (sut/contains? pm :b)))
      (is (nil? (sut/priority pm :b)))))
  (testing "Removing a missing key changes nothing"
    (is (= [[:a 3]] (sut/seq (sut/dissoc (sut/priority-map :a 3) :z))))))

(deftest peek-pop-test
  (testing "Reads and removes the minimum"
    (let [pm (sut/priority-map :a 3 :b 1 :c 2)]
      (is (= [:b 1] (sut/peek pm)))
      (is (= [:c 2] (sut/peek (sut/pop pm))))
      (is (= [[:c 2] [:a 3]] (sut/seq (sut/pop pm))))))
  (testing "At equal priority, first in, first out"
    (is (= [:z :a :m] (map first (sut/seq (sut/priority-map :z 1 :a 1 :m 1)))))))

(deftest composite-priorities-test
  (testing "Vectors are compared element by element"
    (is (= [:b :c :a] (map first (sut/seq (sut/priority-map :a [2 0] :b [1 5] :c [1 7])))))))

(deftest priority-map-by-test
  (testing "Another comparator, e.g. the highest priority first"
    (let [pm (sut/priority-map-by #(compare %2 %1) :a 1 :b 3 :c 2)]
      (is (= [:b 3] (sut/peek pm)))
      (is (= [:b :c :a] (map first (sut/seq pm))))
      (is (= [:c :a] (map first (sut/seq (sut/pop pm)))))))
  (testing "At equal priority for the comparator, first in, first out"
    (is (= [:a :b :c]
           (map first
                (sut/seq (sut/priority-map-by #(compare (mod %1 2) (mod %2 2)) :a 1 :b 3 :c 5)))))))

;; ********************************************************************************
;; Property tests, against a naive model sorting a list again at each operation
;; ********************************************************************************

(defn- model-assoc
  "Naive model: a vector of `[k p order]`, sorted again when read."
  [{:keys [entries order]
    :as model}
   k
   p]
  (let [old (some #(when (= k (first %)) %) entries)]
    (if (and old (= p (second old)))
      model
      {:entries (conj (filterv #(not= k (first %)) entries) [k p order])
       :order (inc order)})))

(defn- model-dissoc
  [model k]
  (update model :entries (fn [entries] (filterv #(not= k (first %)) entries))))

(defn- model-seq
  [{:keys [entries]}]
  (seq (map (fn [[k p _]] [k p]) (sort-by (fn [[_ p order]] [p order]) entries))))

(defn- model-pop
  [model]
  (if-let [[k _] (first (model-seq model))]
    (model-dissoc model k)
    model))

(def ^:private gen-key (gen/elements [:a :b :c :d :e :f :g :h]))

(def ^:private gen-priority
  "Small values, so priorities are often equal; integers or vectors, never mixed in a run."
  (gen/one-of [(gen/return :int) (gen/return :vector)]))

(defn- gen-op
  [priority-kind]
  (let [gen-p (if (= :int priority-kind) (gen/choose 0 5) (gen/vector (gen/choose 0 2) 2))]
    (gen/frequency [[5 (gen/tuple (gen/return :assoc) gen-key gen-p)]
                    [2 (gen/tuple (gen/return :dissoc) gen-key)]
                    [2 (gen/return [:pop])]])))

(def ^:private gen-ops (gen/bind gen-priority #(gen/vector (gen-op %) 0 60)))

(defn- apply-op
  [[pm model] [op k p]]
  (case op
    :assoc [(sut/assoc pm k p) (model-assoc model k p)]
    :dissoc [(sut/dissoc pm k) (model-dissoc model k)]
    :pop [(sut/pop pm) (model-pop model)]))

(defn- states
  "The successive `[priority-map model]` while applying `ops`."
  [ops]
  (reductions apply-op
              [(sut/priority-map)
               {:entries []
                :order 0}]
              ops))

(defspec same-as-naive-model-test
         200
         (prop/for-all [ops gen-ops]
                       (every? (fn [[pm model]]
                                 (let [expected (model-seq model)]
                                   (and (= expected (sut/seq pm))
                                        (= (first expected) (sut/peek pm))
                                        (= (count expected) (sut/count pm))
                                        (every? (fn [[k p]] (= p (sut/priority pm k))) expected))))
                               (states ops))))

(defspec peek-is-the-minimum-test
         200
         (prop/for-all [ops gen-ops]
                       (every? (fn [[pm _]]
                                 (let [[_ p] (sut/peek pm)]
                                   (every? (fn [[_ other-p]] (<= (compare p other-p) 0))
                                           (sut/seq pm))))
                               (states ops))))

(defspec dissoc-then-assoc-keeps-the-count-test
         200
         (prop/for-all [ops gen-ops]
                       (let [[pm _] (last (states ops))]
                         (every? (fn [[k p]]
                                   (= (sut/count pm)
                                      (-> pm
                                          (sut/dissoc k)
                                          (sut/assoc k p)
                                          sut/count)))
                                 (sut/seq pm)))))

(defspec stable-at-equal-priority-test
         200
         (prop/for-all
          [ks (gen/vector-distinct gen-key) p (gen/choose 0 5)]
          (= ks (mapv first (sut/seq (reduce #(sut/assoc %1 %2 p) (sut/priority-map) ks))))))
