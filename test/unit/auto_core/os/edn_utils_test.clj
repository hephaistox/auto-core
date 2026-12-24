(ns auto-core.os.edn-utils-test
  (:require
   [auto-core.os.edn-utils          :as sut]
   [auto-core.os.file               :as build-file]
   [clojure.string                  :as str]
   [clojure.test                    :refer [deftest is]]
   [clojure.test.check.clojure-test :refer [defspec]]
   [clojure.test.check.generators   :as gen]
   [clojure.test.check.properties   :as prop]))

(def ^:private gen-edn
  "Data nested in maps, vectors, sets and lists, whose leaves are of each kind edn writes, with and without namespace."
  (gen/recursive-gen (fn [inner]
                       (gen/one-of [(gen/map gen/keyword-ns inner {:max-elements 4})
                                    (gen/map inner inner {:max-elements 4})
                                    (gen/vector inner 0 4)
                                    (gen/set inner {:max-elements 4})
                                    (gen/list inner)]))
                     (gen/one-of [gen/string-ascii
                                  gen/small-integer
                                  gen/boolean
                                  gen/keyword
                                  gen/keyword-ns
                                  gen/symbol
                                  gen/char-alphanumeric
                                  gen/uuid
                                  (gen/return nil)])))

(def ^:private gen-written
  "Data `write-edn` prints: a string is written as it is, the text of an edn file already."
  (gen/such-that (complement string?) gen-edn 100))

(defn- edn-file
  "Path of a file of a temporary directory, not created yet."
  []
  (str (build-file/create-temp-dir "edn-utils") "written.edn"))

(def ^:private filepath (delay (edn-file)))

(defspec write-then-read-test
         50
         (prop/for-all [content gen-written]
                       (let [{:keys [status]} (sut/write-edn @filepath nil content)]
                         (and (= :success status)
                              (= {:status :success
                                  :edn content}
                                 (select-keys (sut/read-edn nil @filepath) [:status :edn]))
                              (str/ends-with? (slurp @filepath) "\n")))))

(deftest unreadable-file-test
  (is (= :file-loading-fail (:status (sut/read-edn nil (edn-file))))
      "REQ-FIC-003 a missing file is told by its status")
  (let [f (edn-file)]
    (spit f "{:a")
    (is (= :edn-failed (:status (sut/read-edn nil f))) "REQ-FIC-004 so is an invalid edn")))
