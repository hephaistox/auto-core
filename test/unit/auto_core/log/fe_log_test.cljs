(ns auto-core.log.fe-log-test
  (:require
   [auto-core.log.fe-log :as sut]
   [auto-core.log.mask   :as log-mask]
   [cljs.test            :refer          [deftest is]
                         :include-macros true]))

(deftest log-fatal-test
  (is (= "foo bar" (with-out-str (sut/log [:auto-core.log.registry/print] :fatal "foo" "bar")))
      "Fatal is always printing something")
  (is (= '((clojure.core/apply
            clojure.core/juxt
            (auto-core.log.fe-log/logger-ids-to-logger-fns [:auto-core.log.registry/print]))
           "auto-core.log.fe-log-test"
           :fatal
           "foo"
           "bar")
         (macroexpand '(sut/log [:auto-core.log.registry/print] :fatal "foo" "bar")))
      "Macroexpansion is resolving until the key of the chosen method"))

(deftest log-exception-test
  (is (= '((clojure.core/apply
            clojure.core/juxt
            (auto-core.log.fe-log/logger-ids-to-logger-fns [:auto-core.log.registry/print]))
           "auto-core.log.fe-log-test"
           :trace
           "bar"
           (ex-info "foo" {}))
         (macroexpand
          '(sut/log-exception [:auto-core.log.registry/print] :trace (ex-info "foo" {}) "bar")))
      "The exception and the message are given to every logger"))

(deftest trace-test
  (is (= "" (with-out-str (sut/log [:auto-core.log.registry/no-op] :trace "foo" "bar")))
      "Trace is not accepted in log namespace test rule"))

(deftest sensitive-keys-test
  (log-mask/reset-sensitive-keys! #{:password})
  (is (= "{:login anthony, :password ***}"
         (with-out-str (sut/log [:auto-core.log.registry/print]
                                :info
                                {:login "anthony"
                                 :password "secret"})))
      "A sensitive key is never written in clear")
  (log-mask/reset-sensitive-keys! #{}))

(deftest unknown-logger-test
  (is (= "foo" (with-out-str (sut/log [:auto-core.log.registry/print :unknown/logger] :info "foo")))
      "A logger without implementation is discarded, the others still log")
  (is (= "" (with-out-str (sut/log [:unknown/logger] :info "foo")))
      "With no known logger, the log does nothing"))

(deftest additional-message-test
  (is (= "Why {:a 1}"
         (with-out-str (sut/log-data [:auto-core.log.registry/print] :info {:a 1} "Why")))
      "The message given with data is written with them")
  (is (= "{:a 1}" (with-out-str (sut/log-data [:auto-core.log.registry/print] :info {:a 1})))
      "Without message, only the data are written"))
