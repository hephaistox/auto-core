(ns auto-core.test-helpers
  "Helpers shared by the tests: printers recording what is printed.
  Same as `auto-build.test-helpers` for the printers."
  (:require
   [auto-core.echo.base :as build-echo-base]
   [clojure.string      :as str]))

(def printer-kws
  [:title
   :title-valid
   :title-error
   :subtitle
   :subtitle-error
   :subsubtitle
   :normalln
   :errorln
   :print-cmd
   :exceptionln])

(defn recording-printers
  "Printers storing in the atom `printed` each printed message, as `[printer-kw text]`."
  [printed]
  (into {:uri-str build-echo-base/uri-str}
        (map (fn [kw] [kw
                       (fn [& texts] (swap! printed conj [kw (str/join " " (map str texts))]) nil)])
             printer-kws)))

(defn printed-by
  "The texts of `printed` printed by the printer `kw`."
  [printed kw]
  (keep (fn [[k text]] (when (= k kw) text)) @printed))

(defn printed?
  "Is `part` in a text of `printed` printed by `kw`?"
  [printed kw part]
  (boolean (some #(str/includes? % part) (printed-by printed kw))))
