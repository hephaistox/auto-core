(ns auto-core.web.domain.static-test
  (:require
   [auto-core.web.domain.static :as sut]
   #?(:clj [clojure.test :refer [deftest is]]
      :cljs [cljs.test :refer-macros [deftest is]])))

(deftest compact-test
  (is
   (=
    "a,b{color:red;margin:0 1px}p{top:0}"
    (sut/compact
     "/* é 🙂\n * two lines */\na,\nb {\n  color:red;\n  margin:0  1px;\n}\n/* x */p { top:0; }")))
  (is (= "a{content:\"\u00a0\"}" (sut/compact "a { content:\"\u00a0\" }"))
      "a no-break space is a content, not a layout"))

(def ^:private files {"/css/site.css" {:hash "34f0a84f"}})

(deftest fingerprinted-test
  (is (= "/css/site.34f0a84f.css" (sut/fingerprinted files "/css/site.css")))
  (is (= "/other.css" (sut/fingerprinted files "/other.css"))))

(deftest with-fingerprints-test
  (is (= "<link href=\"/css/site.34f0a84f.css\"><a href=\"/fr/\"><img src=\"/other.png\">"
         (sut/with-fingerprints
          files
          "<link href=\"/css/site.css\"><a href=\"/fr/\"><img src=\"/other.png\">"))))
