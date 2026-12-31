(ns auto-core.web.delivery-test
  "What auto-core delivers to the sites, in the jar of each: its code and the files listed in the README."
  (:require
   [clojure.java.io :as io]
   [clojure.test    :refer [deftest is]]))

(defn- resource-files
  "The files of the server's resources, relative to their directory, Finder files left out."
  []
  (let [root (io/file "resources")]
    (->> (file-seq root)
         (filter #(.isFile ^java.io.File %))
         (remove #(= ".DS_Store" (.getName ^java.io.File %)))
         (map #(str (.relativize (.toPath root) (.toPath ^java.io.File %))))
         set)))

(deftest delivered-resources-test
  (is
   (= #{"auto_core/web/js/proof.js" "auto_core/web/js/proof-solver.js" "auto_core/web/js/errors.js"
        "auto_core/web/js/preferences.js" "auto_core/web/js/theme.js" "auto_core/web/js/menu.js"
        "auto_core/web/js/printable.js" "auto_core/web/js/form.js"
        "auto_core/web/css/print-base.css"}
      (resource-files))
   "Only the scripts and the style sheet the sites copy: no journal configuration, no test file, no unused asset"))
