(ns auto-core.log.static-ns-level-test
  (:require
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])
   [auto-core.log.registry        :as log-registry]
   [auto-core.log.static-ns-level :as sut]
   [auto-core.log.strategy        :as log-strategy]))

(deftest ns-rules-test
  (let [ns-chooser-stub (sut/make-static-ns-level-strategy sut/ns-rules)]
    (is (every? (set (keys log-registry/strategies-registry))
                (log-strategy/rule-ids ns-chooser-stub))
        "Check all used strategies are known strategies in `auto-core.log.strategy/registry`")))

(def project-rules
  [{:rule-id :app-db
    :re #"my-app.db.*"
    :min-level :debug
    :logger ::log-registry/print}
   {:rule-id :default
    :env :production
    :min-level :error
    :logger ::log-registry/text-based}])

(deftest default-rules-test
  (testing "Default rules of auto-core cite no namespace of another project"
    (is (every? (fn [{:keys [re]}] (or (nil? re) (re-find #"^auto-core" (str re)))) sut/ns-rules))))

(deftest apply-ns-rule-test
  (testing "ns outside the scope are rejected"
    (is (nil? (sut/apply-ns-rule "other-app.db" (first project-rules))))
    (is (nil? (sut/apply-ns-rule "my-app.db" {:rule-id :default}))))
  (testing "ns matching the scope are accepted"
    (is (map? (sut/apply-ns-rule "my-app.db.query" (first project-rules))))))

(deftest choose-logger-test
  (let [apply-strategy* (partial log-strategy/apply-strategy
                                 (sut/make-static-ns-level-strategy {:env :dev} sut/ns-rules))]
    (is (= [:auto-core.log.registry/text-based] (apply-strategy* "auto-core" :fatal))
        "One matching is returning the expected match")
    (is (= [:auto-core.log.registry/no-op] (apply-strategy* "auto-core" :debug))
        "Under info, the default rule writes nothing")
    (is (= [:auto-core.log.registry/text-based] (apply-strategy* "non-existing-namespace" :fatal))
        "Default logger is text-based")))

(deftest covers-test
  (testing "A rule covers the namespaces its expression matches"
    (is (sut/covers? project-rules :dev "my-app.db.query"))
    (is (not (sut/covers? (take 1 project-rules) :dev "my-app.web"))))
  (testing "A default rule of the project covers every namespace of its environment"
    (is (sut/covers? project-rules :production "my-app.web"))
    (is (not (sut/covers? project-rules :dev "my-app.web")))))

(deftest project-first-strategy-test
  (let [apply-strategy* (fn [env ns level]
                          (log-strategy/apply-strategy
                           (sut/make-project-first-strategy {:env env} project-rules sut/ns-rules)
                           ns
                           level))]
    (testing "Rules of the project apply first to the namespaces they cover"
      (is (= [:auto-core.log.registry/print] (apply-strategy* :dev "my-app.db.query" :debug))
          "debug is written, where auto-core's default would silence it"))
    (testing "auto-core's default rules apply to the namespaces the project doesn't cover"
      (is (= [:auto-core.log.registry/no-op] (apply-strategy* :dev "my-app.web" :debug)))
      (is (= [:auto-core.log.registry/text-based] (apply-strategy* :dev "my-app.web" :info))))
    (testing "A default rule of the project replaces auto-core's defaults in its environment"
      (is (= [:auto-core.log.registry/no-op] (apply-strategy* :production "my-app.web" :info)))
      (is (= [:auto-core.log.registry/text-based]
             (apply-strategy* :production "my-app.web" :error))))
    (testing "Every logger of both rule sets is known"
      (is (every? (set (keys log-registry/strategies-registry))
                  (log-strategy/rule-ids
                   (sut/make-project-first-strategy {:env :dev} project-rules sut/ns-rules)))))))

(deftest declare-project-rules-test
  (sut/reset-project-rules! [])
  (sut/declare-project-rules! (take 1 project-rules))
  (sut/declare-project-rules! (drop 1 project-rules))
  (is (= project-rules @sut/project-rules) "Rules are added in their declaration order")
  (sut/reset-project-rules! []))

(deftest project-rules-validated-test
  (testing "Rules are checked when declared, and refused when malformed"
    (sut/reset-project-rules! [])
    (try (is (thrown? #?(:clj Exception
                         :cljs :default)
                      (sut/declare-project-rules! [{:re "my-app"
                                                    :logger ::log-registry/print}]))
             "A regular expression given as a string")
         (is (thrown? #?(:clj Exception
                         :cljs :default)
                      (sut/declare-project-rules! [{:min-level :verbose
                                                    :logger ::log-registry/print}]))
             "An unknown level")
         (is (thrown? #?(:clj Exception
                         :cljs :default)
                      (sut/reset-project-rules! [{:rule-id :default}]))
             "A rule without logger")
         (is (= [] @sut/project-rules) "A refused rule is not declared")
         (finally (sut/reset-project-rules! [])))))
