(ns auto-core.web.minify-test
  "What the build takes out of the style sheets and the scripts (tools/minify.clj, socle:REQ-SOB-004)."
  (:require
   [clojure.test :refer [are deftest is]]))

(load-file "tools/minify.clj")

(def ^:private css (resolve 'tools.minify/css))
(def ^:private js (resolve 'tools.minify/js))

(deftest a-style-sheet-loses-its-comments-and-layout-test
  (are [expected text] (= expected (css text))
   "a{color:red}" "/* why */\na {\n  color: red;\n}\n"
   "a,b>c{margin:0 auto;top:0}" "a,\nb>c {\n  margin: 0 auto;\n  top: 0;\n}"
   "a :hover{top:0}a:hover{top:1px}" "a :hover { top: 0 }\na:hover { top: 1px }"
   "a{width:calc(100% - 200px)}" "a { width: calc(100% - 200px); }"
   "@media (min-width:600px) and (prefers-color-scheme:dark){a{top:0}}"
    "@media (min-width: 600px) and (prefers-color-scheme: dark) {\n  a { top: 0; }\n}"
   "a::after{content:\" ( ; /* x */ }  \" / \"\"}"
    "a::after { content: \" ( ; /* x */ }  \" / \"\"; }"
   "/*! a licence;  kept */ a{top:0}" "/*! a licence;  kept */\na { top: 0; }"))

(deftest a-script-loses-its-lines-of-comment-test
  (is (= "var a = \"// x\"; // y\nif (a)\nb()"
         (js "// why\nvar a = \"// x\"; // y\n\n  if (a)\n    b()\n")))
  (is (= "var a = `${b}: // c`;" (js "  // why\n  var a = `${b}: // c`;")))
  (is (thrown? clojure.lang.ExceptionInfo (js "var a = `x\n  // y`;"))))
