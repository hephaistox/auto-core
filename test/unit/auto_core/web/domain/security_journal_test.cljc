(ns auto-core.web.domain.security-journal-test
  (:require
   [auto-core.web.domain.security-journal :as sut]
   [clojure.test                          :refer [deftest is testing]]))

(def ^:private hour (* 60 60 1000))
(def ^:private day (* 24 hour))
(def ^:private t0 (* 20000 day))

(def ^:private event
  {:kind "csrf"
   :source "aaa"
   :entry "/contact"})

(defn- journal
  "The journal after the events `[now event]`, `max-lines` a day."
  [max-lines events]
  (reduce (fn [j [now e]] (sut/add j max-lines now e)) {} events))

(deftest events-alike-within-an-hour-make-one-line-test
  (is (= {(assoc event :at t0) 1000} (:lines (journal 10 (repeat 1000 [(+ t0 5) event])))))
  (is (= {(assoc event :at t0) 1
          (assoc event :at (+ t0 hour)) 1}
         (:lines (journal 10 [[(+ t0 (dec hour)) event] [(+ t0 hour) event]])))
      "another hour, another line")
  (is (= 2 (count (:lines (journal 10 [[t0 event] [t0 (assoc event :source "bbb")]]))))
      "another source, another line"))

(deftest a-day-opens-a-bounded-number-of-lines-test
  (let [flood (for [i (range 1000)] [(+ t0 hour) (assoc event :source (str i))])
        lines (:lines (journal 10 flood))]
    (is (= 11 (count lines)))
    (is (= 990
           (lines {:at t0
                   :kind "csrf"}))
        "past the bound, one line of the kind counts the rest")
    (testing "a line already open still counts"
      (is (= 2
             (get (:lines (journal 10 (concat flood (take 1 flood))))
                  (assoc event :at (+ t0 hour) :source "0")))))
    (testing "the next day starts afresh"
      (is (= 1
             (get (:lines (journal 10 (concat flood [[(+ t0 day) event]])))
                  (assoc event :at (+ t0 day))))))))

(deftest a-line-handed-to-the-storage-stays-open-test
  (let [j (dissoc (journal 1 [[t0 event]]) :lines)]
    (is (= {(assoc event :at t0) 1} (:lines (sut/add j 1 (+ t0 1) event)))
        "the same line again, not one more of the day")))

(deftest lines-not-stored-are-put-back-test
  (is (= {(assoc event :at t0) 5}
         (:lines (sut/put-back (journal 10 [[t0 event] [t0 event]]) {(assoc event :at t0) 3})))))
