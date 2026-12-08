(ns auto-core.uuid
  "Generate uuid, is a proxy to `http://danlentz.github.io/clj-uuid/`.
  Time based version is based on [collosal squuid](https://github.com/yetanalytics/colossal-squuid)."
  (:require
   [com.yetanalytics.squuid]
   #?(:clj [clj-uuid :as uuid])))

(defn time-based-uuid
  "Generate a time based `uuid`, so sorting uuid is sorting chronologically"
  []
  (com.yetanalytics.squuid/generate-squuid))

(defn unguessable
  "Generate a `uuid`, when the uuid should not be guessed: drawn from a cryptographic generator, `SecureRandom` on the
  JVM, `crypto.randomUUID` in the browser and Node.js."
  []
  #?(:clj (uuid/v4)
     :cljs (uuid (.randomUUID js/globalThis.crypto))))
