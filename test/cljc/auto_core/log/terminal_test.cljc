(ns auto-core.log.terminal-test
  "REQ-NFR-003 : the log on the terminal, in Clojure and in ClojureScript."
  (:require
   #?(:clj [clojure.test :refer [deftest is]]
      :cljs [cljs.test :refer [deftest is] :include-macros true])
   [auto-core.log.terminal :as sut]))

(deftest log-test
  (is (= "a b\n" (with-out-str (sut/log "a" "b"))) "One line, its parts separated by a space"))
