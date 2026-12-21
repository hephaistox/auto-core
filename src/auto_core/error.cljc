(ns auto-core.error
  "Errors handled the same way on every platform, so a portable code holds no platform difference.

  `try-all` catches any error raised by an expression: an `Exception` on the JVM and in .NET, any thrown value in
  JavaScript."
  #?(:cljs (:require-macros [auto-core.error])))

(defmacro try-all
  "Returns the value of `expr`, or, if it raises an error, `(handler error)`.

  ```clojure
  (try-all (f x) (fn [e] {:error (ex-message e)}))
  ```"
  [expr handler]
  `(try ~expr (catch ~(if (:ns &env) :default 'Exception) e# (~handler e#))))
