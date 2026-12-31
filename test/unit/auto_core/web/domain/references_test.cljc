(ns auto-core.web.domain.references-test
  (:require
   [auto-core.web.domain.references :as sut]
   [clojure.string                  :as str]
   #?(:clj [clojure.test :refer [deftest is]]
      :cljs [cljs.test :refer-macros [deftest is]])))

(def ^:private alternates
  {:en "/en/a"
   :fr "/fr/a"})

(deftest links-test
  (is (= ["<link rel=\"canonical\" href=\"https://example.org/fr/a?b=1&amp;c=2\" />"
          "<link rel=\"alternate\" hreflang=\"en\" href=\"https://example.org/en/a\" />"
          "<link rel=\"alternate\" hreflang=\"fr\" href=\"https://example.org/fr/a\" />"]
         (sut/links "example.org" "/fr/a?b=1&c=2" (into (sorted-map) alternates)))))

(deftest preview-test
  (let [tags (str/join (sut/preview "example.org"
                                    "/fr/a"
                                    {:site-name "Example"
                                     :locale "fr_FR"
                                     :title "A &amp; B"
                                     :description "D"
                                     :image "/og.png"
                                     :width 1200
                                     :height 630}))]
    (is (str/includes? tags "<meta property=\"og:url\" content=\"https://example.org/fr/a\" />"))
    (is (str/includes? tags
                       "<meta property=\"og:image\" content=\"https://example.org/og.png\" />"))
    (is (str/includes? tags "<meta property=\"og:image:width\" content=\"1200\" />"))
    (is (str/includes? tags "content=\"A &amp; B\"") "HTML already")))

(deftest sitemap-test
  (let [plan (sut/sitemap "example.org"
                          [alternates {:fr "/fr/b"}])]
    (is (= #{"https://example.org/en/a" "https://example.org/fr/a" "https://example.org/fr/b"}
           (set (map second (re-seq #"<loc>([^<]+)</loc>" plan)))))
    (is (= 5 (count (re-seq #"xhtml:link rel" plan)))
        "each address names every language of its page")))

(deftest robots-test
  (is (str/includes? (sut/robots "example.org") "Sitemap: https://example.org/sitemap.xml\n")))
