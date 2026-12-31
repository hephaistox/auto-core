(ns auto-core.web.domain.references
  "How the search engines and the social networks know the pages of a site: their reference address, those of their other
  languages, the plan of the site, and what is shown of a link. An address is a path, `/fr/privacy`, on `host`, the canonical
  one; `alternates` are those of a page, `{lang address}`."
  (:require
   [clojure.string :as str]))

(defn- absolute [host address] (str "https://" host address))

(defn escaped
  "`text`, to be put in an attribute or an element, of HTML as of XML."
  [text]
  (str/escape (str text)
              {\& "&amp;"
               \< "&lt;"
               \> "&gt;"
               \" "&quot;"}))

(defn links
  "The tags of the head of a page known at `reference`: this address and that of each language (socle:REQ-REF-001,
  socle:REQ-REF-006)."
  [host reference alternates]
  (cons (str "<link rel=\"canonical\" href=\"" (escaped (absolute host reference)) "\" />")
        (for [[lang address] alternates]
          (str "<link rel=\"alternate\" hreflang=\""
               (name lang)
               "\" href=\""
               (escaped (absolute host address))
               "\" />"))))

(defn preview
  "The tags of the head of a page known at `reference`, for what a messaging service or a social network shows of a link to it
  (socle:REQ-REF-007). `locale` is `fr_FR`, `image` a path, whose `width` and `height` are in pixels. `title` and `description` are HTML, those of the
  head of the page: what they hold of a visitor is already [[escaped]]."
  [host reference {:keys [site-name locale title description image width height]}]
  (for [[property content] [["og:type" "website"]
                            ["og:site_name" site-name]
                            ["og:locale" locale]
                            ["og:title" title]
                            ["og:description" description]
                            ["og:url" (absolute host reference)]
                            ["og:image" (absolute host image)]
                            ["og:image:width" width]
                            ["og:image:height" height]]]
    (str "<meta property=\"" property "\" content=\"" content "\" />")))

(defn sitemap
  "The plan of the site: every page of `pages`, each its `alternates`, in each language (socle:REQ-REF-004)."
  [host pages]
  (str
   "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\""
   " xmlns:xhtml=\"http://www.w3.org/1999/xhtml\">\n"
   (str/join (for [alternates pages
                   [_ address] alternates]
               (str "<url><loc>"
                    (escaped (absolute host address))
                    "</loc>"
                    (str/join (for [[lang other] alternates]
                                (str "<xhtml:link rel=\"alternate\" hreflang=\""
                                     (name lang)
                                     "\" href=\""
                                     (escaped (absolute host other))
                                     "\"/>")))
                    "</url>\n")))
   "</urlset>\n"))

(defn robots
  "The `robots.txt` of a site open to all of them, which names its plan."
  [host]
  (str "User-agent: *\nAllow: /\nSitemap: " (absolute host "/sitemap.xml") "\n"))
