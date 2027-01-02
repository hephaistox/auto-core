(ns auto-core.web.domain.form
  "The fields of a form: what it may send, and the token put in it. No technology here: the token is worked out, and the
  requests are read, in `auto-core.web.form`."
  (:require
   [clojure.string :as str]))

(def token-field "The field holding the token of the session." "token")

(def trap
  "The field a robot fills in and a visitor does not see: the site hides it from the screen and from screen readers."
  "website")

(defn- blank?
  "Whether the text `value` only has blanks, the separators of Unicode being some: the same ones on every platform."
  [value]
  (some? (re-matches
          #"[\u0009-\u000d\u001c-\u0020\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]*"
          value)))

(defn problem
  "Why the `form-params` are not those of a form of `fields`, `{name longest length}`: `:unknown-field`,
  `:repeated-field`, `:too-long` or `:trap`; nil when they are."
  [fields form-params]
  (some (fn [[field value]]
          (cond
            (not (string? value)) :repeated-field
            (= trap field) (when-not (blank? value) :trap)
            (= token-field field) (when (< 64 (count value)) :too-long)
            (not (contains? fields field)) :unknown-field
            (< (fields field) (count value)) :too-long))
        form-params))

(defn with-token
  "`html`, each form that sends something holding `token`."
  [html token]
  (str/replace html
               #"<form\b[^>]*\bmethod=\"post\"[^>]*>"
               #(str % "<input type=\"hidden\" name=\"" token-field "\" value=\"" token "\" />")))
