(ns auto-core.web.page-styles-test
  "The style sheet the build of a site makes for each page (tools/page_styles.clj, REQ-OUT-012, socle:REQ-SOB-004)."
  (:require
   [auto-core.web.http-request.preferences :as preferences]
   [clojure.java.io                        :as io]
   [clojure.string                         :as str]
   [clojure.test                           :refer [are deftest is testing]])
  (:import (java.nio.file Files)
           (java.nio.file.attribute FileAttribute)))

(load-file "tools/page_styles.clj")

(def ^:private page-css (resolve 'tools.page-styles/page-css))
(def ^:private words (resolve 'tools.page-styles/words))
(def ^:private split! (resolve 'tools.page-styles/split!))

(deftest only-what-can-not-apply-is-left-out-test
  (are [expected css]
   (= expected
      (page-css css (words "<main class=\"card big\" id=\"top\"><a href=\"#\">x</a></main>")))
   ".card{top:0}" ".card{top:0}.tile{top:0}"
   "a,.card>a{top:0}" "a,.tile a,.card>a{top:0}"
   "#top a:hover{top:0}" "#top a:hover{top:0}#bottom a:hover{top:0}"
   "a:not(.tile){top:0}" "a:not(.tile){top:0}"
   ":where(html[data-theme=\"dark\"]) .card{top:0}"
    ":where(html[data-theme=\"dark\"]) .card{top:0}:where(html) .tile{top:0}"
   ":is(.tile,.card)::before{content:\"},.x{\"}" ":is(.tile,.card)::before{content:\"},.x{\"}"
   "@media print{.card{top:0}}" "@media print{.card{top:0}.tile{top:0}}@media print{.tile{top:0}}"
   "/*! licence */a{top:0}" "/*! licence */a{top:0}"
   "*{top:0}@font-face{src:url(a.woff2)}" "*{top:0}@font-face{src:url(a.woff2)}"
   "@keyframes in{to{top:0}}a{animation:in 1s}"
    "@keyframes in{to{top:0}}@keyframes out{to{top:0}}a{animation:in 1s}"))

(deftest what-the-server-writes-in-every-page-keeps-its-rules-test
  (let [html (preferences/controls {:path "/fr/index.html"
                                    :lang :fr
                                    :mode :dark
                                    :langs [:fr :en]})
        names (into (set (map second (re-seq #"<([a-z]+)" html)))
                    (mapcat #(str/split (second %) #" ") (re-seq #"class=\"([^\"]+)\"" html)))]
    (is (empty? (remove @(resolve 'tools.page-styles/preferences-words) names)))))

(defn- site
  "A folder holding `files`, `{path text}`."
  [files]
  (let [dir (.toFile (Files/createTempDirectory "page-styles" (make-array FileAttribute 0)))]
    (doseq [[path text] files]
      (io/make-parents (io/file dir path))
      (spit (io/file dir path) text))
    dir))

(def ^:private page
  "<html><head>\n    <link href=\"../css/a.css\" rel=\"stylesheet\">\n    <link rel=\"stylesheet\" href=\"/lib/b.css\">\n    <link rel=\"icon\" href=\"/i.png\"></head>")

(deftest each-page-gets-one-style-sheet-test
  (let [dir (site {"css/a.css" ".one{top:0}.two{top:0}.late{top:0}.told{top:0}"
                   "lib/b.css" ".one{background:url(\"img/x.png?v#y\")}"
                   "js/s.js" "add('late')"
                   "fr/one.html" (str page "<p class=\"one\"><script src=\"/js/s.js\"></script>")
                   "en/two.html" (str page "<p class=\"two\"><!-- TOLD -->")
                   "bare.html" "<p>"})
        sizes (split! dir #(when (str/includes? % "TOLD") ["told"]))
        text #(slurp (io/file dir %))]
    (testing "of its own rules, those of its scripts and those the site tells, in the same order"
      (is (= ".one{top:0}.late{top:0}.one{background:url(\"/lib/img/x.png?v#y\")}"
             (text "css/page-fr-one.css")))
      (is (= ".two{top:0}.told{top:0}" (text "css/page-en-two.css"))))
    (testing "the only one it links, its other links kept"
      (is (= ["/css/page-fr-one.css" "/i.png"]
             (map second (re-seq #"href=\"([^\"]+)" (text "fr/one.html"))))))
    (testing "the ones replaced are deleted, a page without a style sheet is left as it is"
      (is (= #{"page-fr-one.css" "page-en-two.css"} (set (.list (io/file dir "css")))))
      (is (empty? (.list (io/file dir "lib"))))
      (is (= "<p>" (text "bare.html"))))
    (is (= {"en/two.html" 23
            "fr/one.html" 65}
           sizes))))

(deftest a-style-sheet-still-cited-stays-test
  (let
    [dir
     (site
      {"css/a.css" "p{top:0}"
       "css/print.css" "p{top:1px}"
       "a.html"
       "<link href=\"css/a.css\" rel=\"stylesheet\"><link href=\"css/print.css\" rel=\"stylesheet\" media=\"print\"><p>"
       "b.html" "<link href=\"css/print.css\" rel=\"stylesheet\"><p>"
       "c.html" "<link href=\"https://other.example/x.css\" rel=\"stylesheet\"><p>"})]
    (split! dir)
    (is (= #{"print.css" "page-a.css" "page-b.css"} (set (.list (io/file dir "css")))))
    (is (str/includes? (slurp (io/file dir "c.html")) "other.example"))))
