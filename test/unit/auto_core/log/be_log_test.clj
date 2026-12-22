(ns auto-core.log.be-log-test
  (:require
   [auto-core.log                 :as core-log]
   [auto-core.log.be-log          :as sut]
   [auto-core.log.be-registry]
   [auto-core.log.mask            :as log-mask]
   [auto-core.log.registry]
   [auto-core.log.static-ns-level :as log-static-ns-level]
   [auto-core.log.tools-logging]
   [clojure.string                :as str]
   [clojure.test                  :refer [deftest is testing]]))

(deftest log-test
  (testing
    "Log expand to text-based tools.logging. Meaning the strategy applied at compile time, and as expected"
    (is (= (macroexpand `(core-log/trace "Hey"))
           (macroexpand `(sut/log [:auto-core.log.registry/no-op] :trace "Hey"))))
    (is (= `((juxt ~auto-core.log.be-registry/no-op-fn) ~*ns* :trace "Hey" "Ho")
           (macroexpand `(sut/log [:auto-core.log.registry/no-op] :trace "Hey" "Ho")))))
  (testing "Fatal expand to print. Meaning the strategy applied at compile time, and as expected"
    (is (= `((juxt ~auto-core.log.tools-logging/log-fn) ~*ns* :fatal "Hey")
           (macroexpand `(core-log/fatal "Hey")))))
  (testing "Fatal is happening and printing the expected string"
    (is (= "Hey\n" (with-out-str (sut/log [:auto-core.log.registry/print] :fatal "Hey")))))
  (testing "Trace is happening and printing the expected string"
    (is (= "Hey\n" (with-out-str (sut/log [:auto-core.log.registry/print] :trace "Hey"))))))

(deftest fatal-exception-test
  (testing "Printed strategy applies to exception when fatal level is caught\n"
    (is (str/starts-with? (with-out-str (sut/log-exception [:auto-core.log.registry/print]
                                                           :fatal
                                                           (ex-info "msg" {:data :foo})))
                          "#error {\n :cause msg"))))

(deftest fatal-format-test
  (testing "Expansion"
    (is (= `((juxt ~auto-core.log.be-registry/simple-print)
             ~*ns*
             :fatal
             (format "Hello %s and %s" "mati" "anthony"))
           (macroexpand `(sut/log-format [:auto-core.log.registry/print]
                                         :fatal "Hello %s and %s"
                                         "mati" "anthony")))))
  (testing "Printed strategy applies to exception when fatal level is caught"
    (is (= "Hello mati and anthony\n"
           (with-out-str (sut/log-format [:auto-core.log.registry/print]
                                         :fatal "Hello %s and %s"
                                         "mati" "anthony"))))))

(deftest sensitive-keys-test
  (testing "A sensitive key is never written in clear"
    (log-mask/reset-sensitive-keys! #{:password})
    (try (is (= "{:login anthony, :password ***}\n"
                (with-out-str (sut/log [:auto-core.log.registry/print]
                                       :info
                                       {:login "anthony"
                                        :password "secret"}))))
         (is (not (re-find #"secret"
                           (with-out-str (sut/log-exception [:auto-core.log.registry/print]
                                                            :error
                                                            (ex-info "msg"
                                                                     {:password "secret"}))))))
         (finally (log-mask/reset-sensitive-keys! #{})))))

(deftest declare-rules-test
  (testing "Rules declared by the project choose the loggers at the next macro expansion"
    (log-static-ns-level/reset-project-rules! [])
    (try (is (nil? (macroexpand-1 `(core-log/declare-rules! [{:rule-id :this-test
                                                              :re #"auto-core.log.be-log-test"
                                                              :min-level :trace
                                                              :logger
                                                              :auto-core.log.registry/print}]))))
         (binding [*ns* (the-ns 'auto-core.log.be-log-test)]
           (is (= `((juxt ~auto-core.log.be-registry/simple-print) ~*ns* :trace "Hey")
                  (macroexpand `(core-log/trace "Hey")))
               "trace is printed, where auto-core's default would silence it"))
         (finally (log-static-ns-level/reset-project-rules! [])))))

(deftest additional-message-test
  (testing "The message given with an exception or data is written with it"
    (is (= "Why {:a 1}\n"
           (with-out-str (sut/log-data [:auto-core.log.registry/print] :info {:a 1} "Why"))))
    (is (re-find
         #"^Why #error"
         (with-out-str
           (sut/log-exception [:auto-core.log.registry/print] :info (ex-info "e" {}) "Why")))))
  (testing "Without message, only the exception or data are written"
    (is (= "{:a 1}\n" (with-out-str (sut/log-data [:auto-core.log.registry/print] :info {:a 1}))))))
