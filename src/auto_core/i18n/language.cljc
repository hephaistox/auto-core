(ns auto-core.i18n.language
  "Base languages of auto-core, that an application extends with its own.
  Language concept could be enriched with language definition or other data, for instance, the flag of a language, ...

  It is only a place for language description, not to tell where it is supposed to be used."
  (:require
   [auto-core.data.map :as utils-map]))

(defprotocol Languages
  (language [this lang-id]
   "return the language\nParams:\n  * `lang-id`: language id")
  (languages [this]
   "return the list of known languages")
  (languages-ids [this]
   "Set of known ids (set of keywords)")
  (dict-languages-ids [this]
   "Set of known language ids keywords"))

(defrecord AutomatonCoreLanguages [languages]
  Languages
    (language [_ lang-id] (get languages lang-id))
    (languages [_] languages)
    (languages-ids [_] (set (keys languages)))
    (dict-languages-ids [_]
      (set (map first (filter (fn [[_ language]] (:core-dict? language)) languages)))))

(def ^:private core-languages-dict
  "Defines list of known language, the keys are internal identifiers and values are defined with:
  * `core-dict?` tells if that language should be used in dictionary of autamaton-core. This value is a decision, it will be used to check that the dictionary contains all of them
  * `ui-text` the text to show in UI as an identifier of the language.
  * `desc` description of the language"
  {:fr {:core-dict? true
        :ui-text "FR"
        :desc "Français"}
   :en {:core-dict? true
        :ui-text "EN"
        :desc "English"}
   :pl {:ui-text "PL"
        :desc "Polski"}})

(defn merge-languages-map
  "Merge maps in the argument order, so all their data are merged and the ones on the left are lower priority.

  Each map is language definition. Every language of every map is kept: a language declared by one map only is added.
  Params:
  * sequence of languages matching a language id to the language description"
  [& selected-languages-seq]
  (-> (apply utils-map/deep-merge selected-languages-seq)
      utils-map/add-ids))

(defn- languages-refusal
  "Why `languages` is not a map of a language id (keyword) to its description (map), `nil` when it is.

  Checked without `auto-core.schema`: `core-languages` is built when this namespace loads, so the ClojureScript
  compiler would keep malli in the browser code of every application that loads it."
  [languages]
  (if (map? languages)
    (not-empty (into {}
                     (keep (fn [[lang-id description]]
                             (cond
                               (not (keyword? lang-id)) [lang-id
                                                         "the language id should be a keyword"]
                               (not (map? description))
                               [lang-id "the description of the language should be a map"])))
                     languages))
    "should be a map of language ids to their description"))

(defn make-automaton-core-languages
  "Create a `Languages` instance
  Params:
  * `selected-languages` are the languages of the application: they add data to the base languages, and add their own
  The final map consists in the base languages of auto-core and the ones of `selected-languages`
  The language data map are merged, see `merge-languages-map` for details"
  [& selected-languages-seq]
  (doseq [selected-languages selected-languages-seq]
    (when-let [refusal (languages-refusal selected-languages)]
      (throw (ex-info "Languages of the application are invalid"
                      {:error refusal
                       :data selected-languages}))))
  (->AutomatonCoreLanguages (apply merge-languages-map core-languages-dict selected-languages-seq)))

(def core-languages
  "Languages available in `automaton-core`, instance of `Languages`"
  (make-automaton-core-languages))

(def get-core-languages-id "Known language ids in `automaton-core`" (languages-ids core-languages))

(def dict-core-languages-ids
  "Known languages ids in `automaton-core`'s"
  (dict-languages-ids core-languages))
