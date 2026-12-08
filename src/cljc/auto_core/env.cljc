(ns auto-core.env
  "Environment of the execution, as a keyword: `:dev`, `:test`, `:production`...

  * clj: the `env` java system property (`-Denv=production`), `:dev` by default.
  * cljs: `env-name`, set at compile time, e.g. with shadow-cljs `:closure-defines {auto-core.env/env-name \"production\"}`,
  `:dev` by default.

  Log rules are chosen at macro expansion, on the JVM, so for cljs code they follow the `env` system property of the
  compilation."
  #?(:clj (:require
           [auto-core.java-properties :refer [get-java-property]])))

#?(:cljs (goog-define env-name "dev"))

(def env
  "The environment, as a keyword."
  (keyword #?(:clj (get-java-property "env" "dev")
              :cljs env-name)))
