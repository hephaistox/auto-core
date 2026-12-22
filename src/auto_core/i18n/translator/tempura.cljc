(ns auto-core.i18n.translator.tempura
  "Implementation of `automaton-core.i18n.translator/Translator` protocol with [tempura](https://github.com/taoensso/tempura)

  Is an adapter for translation in `automaton-core`, so no web related technology is mentionned there, even if tempura provides them.
  It will be the job of `automton-web` to provide that features"
  (:require
   [auto-core.data.map        :as utils-map]
   [auto-core.env             :as core-env]
   [auto-core.i18n.translator :as core-translator]
   [auto-core.log             :as core-log]
   [auto-core.schema          :as core-schema]
   [taoensso.tempura          :as tempura]))

(def tempura-missing-text
  "Necessary for tempura,  a missing key is expected for all languages marked with `:core-dict?` in `automaton-core.i18n.language`"
  {:en {:missing "The text is missing! :( Please let us know at info@hephaistox.com"}
   :fr {:missing
        "Le texte est manquant! :( Veuillez nous en informer à l'adresse info@hephaistox.com"}})

(defn- append-dictionaries
  "Appends dictionaries
  Params:
  * `dicts` list of dictionaries to append together, the default keys for missing keys and the core dictionary are defaulted"
  [dicts]
  (apply utils-map/deep-merge tempura-missing-text dicts))

(def default-locale "Language used when the requested ones have no translation." :fr)

(defn create-opts
  "Create the options for tempura/tr: French is the fallback language, and the cache is on except in `:dev`.
  Params:
  * `dicts` list of dictionaries to append together, the default keys for missing keys and the core dictionary are defaulted"
  [& dicts]
  (let [cache? (not= :dev core-env/env)]
    {:dict (append-dictionaries dicts)
     :cache-dict? cache?
     :default-locale default-locale
     :cache-locales? cache?}))

(defrecord TempuraTranslator [opts main-langs]
  core-translator/Translator
    (default-languages [_] main-langs)
    (translate [_ langs-id tr-id resources]
      (let [locales (vec (concat langs-id main-langs))
            translated-text (tempura/tr opts locales [tr-id] resources)]
        (core-log/trace "Translate key `"
                        tr-id
                        "`,with locales `"
                        locales
                        "`, -> `"
                        translated-text
                        "`")
        translated-text)))

(defn make-translator
  "Build a TempuraTranslator
  Params:
  * `dicts` ordered list of dictionaries, the last one has the highest priority. A lowest priority dictionary is added with missing keys for tempura in it. You can overide in your own app
  * `main-langs` language defaulted by tempura if not found is a list to accept locales"
  [main-langs & dicts]
  (core-schema/validated [:sequential :keyword]
                         main-langs
                         "Languages of the translator are invalid")
  (core-schema/validated [:sequential [:map-of :keyword :map]]
                         (vec dicts)
                         "Dictionaries of the translator are invalid")
  (-> (apply create-opts dicts)
      (->TempuraTranslator main-langs)))
