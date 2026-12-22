(ns auto-core.log.mask-test
  (:require
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])
   [auto-core.log.mask :as sut]))

(deftest mask-test
  (testing "Values of sensitive keys are masked, the others are kept"
    (is (= {:login "anthony"
            :password "***"}
           (sut/mask #{:password}
                     {:login "anthony"
                      :password "secret"}))))
  (testing "Sensitive keys are masked at any depth"
    (is (= {:users [{:token "***"} {:token "***"}]
            :nested {:deeper #{{:email "***"}}}}
           (sut/mask #{:token :email}
                     {:users [{:token "a"} {:token "b"}]
                      :nested {:deeper #{{:email "a@b.c"}}}}))))
  (testing "The value of a sensitive key is masked whole, even when it is a map"
    (is (= {:password "***"} (sut/mask #{:password} {:password {:clear "secret"}}))))
  (testing "A qualified key is not covered by its unqualified name"
    (is (= {:user/password "secret"} (sut/mask #{:password} {:user/password "secret"}))))
  (testing "Data of an ex-info and of its causes are masked"
    (let [e (sut/mask
             #{:password}
             (ex-info "outer" {:password "secret"} (ex-info "inner" {:password "secret"})))]
      (is (= "outer" (ex-message e)))
      (is (= {:password "***"} (ex-data e)))
      (is (= {:password "***"} (ex-data (ex-cause e))))))
  (testing "Without sensitive keys, data are unchanged"
    (is (= {:password "secret"} (sut/mask #{} {:password "secret"}))))
  (testing "Other values are unchanged"
    (is (= ["text" 12 nil] (sut/mask #{:password} ["text" 12 nil])))))

(deftest declared-keys-test
  (testing "Declared keys are masked, until they are reset"
    (sut/reset-sensitive-keys! #{})
    (sut/declare-sensitive-keys! #{:password})
    (sut/declare-sensitive-keys! [:token])
    (is (= ["***" "***"]
           (->> (sut/mask-all [{:password "a"} {:token "b"}])
                (mapv (comp first vals)))))
    (sut/reset-sensitive-keys! #{})
    (is (= [{:password "a"}] (sut/mask-all [{:password "a"}])))))

(deftest sensitive-keys-validated-test
  (testing "Sensitive keys are a set or a sequence, checked when declared"
    (try (is (thrown? #?(:clj Exception
                         :cljs :default)
                      (sut/declare-sensitive-keys! :password)))
         (is (thrown? #?(:clj Exception
                         :cljs :default)
                      (sut/reset-sensitive-keys! {:password true})))
         (finally (sut/reset-sensitive-keys! #{})))))
