(ns auto-core.web.form
  "What a form may send (socle:REQ-SEC-004, socle:REQ-SEC-006): the fields its entry point names, once each, none longer
  than it says, and nothing in the trap, a field no visitor sees (socle:REQ-SWB-017). Checked before anything reads it.

  Of who is signed in, it also holds the token of their session (socle:REQ-SWB-003): [[with-token]] puts it in every form of
  their pages, [[wrap-form]] refuses the form that has not the right one.

  `form.js`, copied by the site, sends such a form without leaving the page."
  (:require
   [auto-core.schema     :as core-schema]
   [auto-core.web.secret :as secret]
   [clojure.string       :as str])
  (:import (java.util Base64)
           (javax.crypto Mac)
           (javax.crypto.spec SecretKeySpec)))

(def token-field "token")

(defn token
  "The token of the forms of the session whose secret is `session-token`: worked out from it, so kept nowhere, and saying
  nothing of it."
  [^String session-token]
  (let [mac (doto (Mac/getInstance "HmacSHA256")
              (.init (SecretKeySpec. (.getBytes session-token "UTF-8") "HmacSHA256")))]
    (.encodeToString (.withoutPadding (Base64/getUrlEncoder))
                     (.doFinal mac (.getBytes "form" "UTF-8")))))

(defn with-token
  "`html`, each form that sends something holding `token`."
  [html token]
  (str/replace html
               #"<form\b[^>]*\bmethod=\"post\"[^>]*>"
               #(str % "<input type=\"hidden\" name=\"" token-field "\" value=\"" token "\" />")))

(def trap
  "The field a robot fills in and a visitor does not see: the site hides it from the screen and from screen readers."
  "website")

(defn problem
  "Why the `form-params` are not those of a form of `fields`, `{name longest length}`: `:unknown-field`,
  `:repeated-field`, `:too-long` or `:trap`; nil when they are."
  [fields form-params]
  (some (fn [[field value]]
          (cond
            (not (string? value)) :repeated-field
            (= trap field) (when-not (str/blank? value) :trap)
            (= token-field field) (when (< 64 (count value)) :too-long)
            (not (contains? fields field)) :unknown-field
            (< (fields field) (count value)) :too-long))
        form-params))

(defn- unreadable?
  "Whether `request` has a body that is no form."
  [{:keys [headers form-params]}]
  (and (empty? form-params) (not (contains? #{nil "0"} (get headers "content-length")))))

(defn- forged?
  "Whether `request`, of someone signed in, has not the token of their session. A page left open since then may still send
  one when nobody is signed in: it is of no use, and does no harm."
  [{:keys [form-token form-params]}]
  (and form-token (not (secret/same? (get form-params token-field) form-token))))

(defn wrap-form
  "`handler`, given only the requests whose form is one of `fields`, `{name longest length}`, without the token; the others go
  to `(refused request problem)`, the problem being that of [[problem]], `:no-form`, or `:token` when it is the one that lacks.

  The request holds its `:form-params`, read by `ring.middleware.params/wrap-params`, and under `:form-token` the [[token]] of
  the session of who is signed in, if anyone. Checked here, once: an invalid option throws."
  [handler fields refused]
  (core-schema/validated [:tuple [:map-of :string pos-int?] ifn?]
                         [fields refused]
                         "Fields of the form, or what refuses it, are invalid")
  (fn [{:keys [form-params]
        :as request}]
    (if-let [found (cond
                     (unreadable? request) :no-form
                     (forged? request) :token
                     :else (problem fields form-params))]
      (refused request found)
      (handler (update request :form-params dissoc token-field)))))
