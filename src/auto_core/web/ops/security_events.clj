(ns auto-core.web.ops.security-events
  "Security events: logged as one structured line each (socle:REQ-SEC-013), counted, and alerted on past a
  threshold (socle:REQ-JRN-011, socle:REQ-JRN-013).

  The source of an event is the address the rate limits count (`auto-core.web.domain.limits/client-ip`: the last public
  address the host's proxy saw, never one the client wrote itself). It is logged hashed, never in clear
  (socle:REQ-SEC-019): enough to tell one source from many, not to name it. The salt is drawn when the tracker is made and kept in memory only, so a hash is
  meaningless outside this run of the server.

  The application makes one `tracker`, with its thresholds (`{kind {:max n :window-ms m}}`), its clock, what
  an alert does (`:alert!`, given a subject and a text: an e-mail to the operator, say), and what else an
  event does (`:on-event!`: count it by page and entry point, say). The internal
  identifier of the user signed in is logged only for an application that gives it (`:user-fn`): neither the
  counts nor the alerts carry it.

  An application that keeps its events longer than its host's log gives a `:journal`, an atom it owns, and hands it every
  minute to its storage (`flush-journal!`): one line by hour for the events alike, a bounded number a day
  (`auto-core.web.domain.security-journal`)."
  (:require
   [auto-core.log                         :as core-log]
   [auto-core.schema                      :as core-schema]
   [auto-core.web.domain.limits           :as limits]
   [auto-core.web.domain.security-events  :as events]
   [auto-core.web.domain.security-journal :as journal]
   [auto-core.web.middleware              :as middleware]
   [clojure.string                        :as str])
  (:import (java.security MessageDigest SecureRandom)))

(def ^:private tracker-schema
  (into [:map
         [:thresholds {:optional true}
          [:maybe events/thresholds-schema]]
         [:alert-every-ms {:optional true}
          [:maybe nat-int?]]
         [:max-lines {:optional true}
          [:maybe pos-int?]]
         [:journal {:optional true}
          [:maybe
           [:fn {:error/message "should be an atom"}
            #(instance? clojure.lang.IAtom %)]]]]
        (map (fn [k] [k {:optional true}
                      [:maybe ifn?]]))
        [:alert! :clock :source-fn :user-fn :entry-fn :on-event!]))

(defn tracker
  "A tracker of security events. `:thresholds` `{kind {:max n :window-ms m}}`; `:alert!` `(fn [subject text])`,
  called on its own thread; `:clock` the time in ms (`System/currentTimeMillis` by default); `:alert-every-ms`;
  `:source-fn` the source of a request, `auto-core.web.domain.limits/client-ip` by default; `:user-fn` `(fn [req])`,
  the internal identifier of the user signed in, never a name nor an e-mail address, nil without one: not logged by
  default; `:on-event!` `(fn [kind req])`, called on each event; `:journal` the atom where the lines wait for
  [[flush-journal!]], none by default, `:max-lines` the lines a day opens in it, and `:entry-fn` `(fn [req])` the
  name of the entry point there, its address by default: name the pages you publish, not what a scanner asks for. Checked here, once: an invalid one throws."
  [{:keys
    [thresholds alert! clock alert-every-ms source-fn user-fn entry-fn on-event! journal max-lines]
    :as opts}]
  (core-schema/validated tracker-schema
                         opts
                         "Options of the tracker of security events are invalid")
  {:thresholds (or thresholds {})
   :source-fn (or source-fn limits/client-ip)
   :user-fn (or user-fn (fn [_]))
   :entry-fn (or entry-fn :uri)
   :on-event! (or on-event! (fn [_ _]))
   :journal journal
   :max-lines (or max-lines journal/default-max-lines)
   :alert! (or alert! (fn [_ _]))
   :clock (or clock #(System/currentTimeMillis))
   :alert-every-ms (or alert-every-ms events/default-alert-every-ms)
   :salt (let [b (byte-array 16)]
           (.nextBytes (SecureRandom.) b)
           b)
   :state (atom {:events {}
                 :alerted {}})})

(defn source-hash
  "A short hash of the source address `ip`, salted by `tracker`."
  [{:keys [salt]} ip]
  (let [d (MessageDigest/getInstance "SHA-256")]
    (.update d ^bytes salt)
    (.update d (.getBytes (str ip) "UTF-8"))
    (->> (.digest d)
         (take 6)
         (map #(format "%02x" %))
         (apply str))))

(defn event-count
  "Events of `kind` still within its window."
  [{:keys [state]} kind]
  (count (get-in @state [:events kind])))

(defn- user-of
  "The internal identifier of the user of `req`, or nil; a `:user-fn` that fails never loses the event."
  [{:keys [user-fn]} req]
  (try (user-fn req)
       (catch Exception e
         (core-log/warn (str "security-event: user-fn failed: " (middleware/exception-trace e)))
         nil)))

(defn- journal!
  "Add an event to the journal of `tracker`, if it has one; a failure never loses the event."
  [{:keys [journal max-lines entry-fn]}
   now
   kind
   source
   {:keys [request-method]
    :as req}
   user
   detail]
  (when journal
    (try (swap! journal journal/add
           max-lines
           now
           {:kind (name kind)
            :source source
            :method (some-> request-method
                            name
                            events/one-line)
            :entry (some-> (entry-fn req)
                           events/one-line)
            :user (some-> user
                          events/one-line)
            :detail (some-> detail
                            events/one-line)})
         (catch Exception e
           (core-log/warn (str "security-event: not in the journal: "
                               (middleware/exception-trace e)))))))

(defn flush-journal!
  "Hand the lines waiting in `journal` to `store!` `(fn [{line n}])`, and forget them; put them back if it throws, for
  the next flush. `store!` adds `n` to a line it already has: the events of an hour come in several times."
  [journal store!]
  (let [[{:keys [lines]} _] (swap-vals! journal dissoc :lines)]
    (when (seq lines)
      (try (store! lines)
           (catch Exception e
             (swap! journal journal/put-back lines)
             (core-log/warn (str "security-event: journal not stored, kept for the next flush: "
                                 (middleware/exception-trace e))))))))

(defn event!
  "Log a security event of `kind` caused by `req`, with the date, the hashed source, the entry point, the
  reason (`detail`, optional, cut to one short line) and the user signed in when the tracker has a `:user-fn`
  (socle:REQ-SEC-013); count it, and alert if the count passes the threshold of its kind."
  ([tracker kind req] (event! tracker kind req nil))
  ([{:keys [thresholds alert! clock alert-every-ms state source-fn on-event!]
     :as tracker}
    kind
    req
    detail]
   (let [now (clock)
         source (source-hash tracker (source-fn req))
         user (user-of tracker req)
         [_ after] (swap-vals! state
                               #(events/record thresholds
                                               %
                                               kind
                                               now
                                               source
                                               (some-> detail
                                                       events/one-line)
                                               (some->> (:uri req)
                                                        events/one-line
                                                        (str (some-> (:request-method req)
                                                                     name
                                                                     str/upper-case)
                                                             " "))))]
     (core-log/warn (events/log-line kind source req user detail))
     (journal! tracker now kind source req user detail)
     (try (on-event! kind req)
          (catch Exception e
            (core-log/warn (str "security-event: on-event! failed: "
                                (middleware/exception-trace e)))))
     (when (events/alert? thresholds alert-every-ms after kind now)
       (swap! state assoc-in [:alerted kind] now)
       (let [events (get-in after [:events kind])]
         (core-log/error (str "security-alert kind=" (name kind) " count=" (count events)))
         (future (alert! (str "Alerte de sécurité : " (name kind))
                         (events/message thresholds kind events))))))))

(defn wrap-security-events
  "Record the refusals the guards answer with, `{status kind}`, [[auto-core.web.domain.security-events/default-refusals]] unless given: an
  oversized request (413, 431) as `:oversized-request`; a site adds [[auto-core.web.domain.security-events/generic-refusals]] for the 400, 401 and
  403 that no handler records itself. A rate-limit refusal is recorded by the rate limiter's `:on-refusal`,
  which knows the rule."
  ([handler tracker] (wrap-security-events handler tracker events/default-refusals))
  ([handler tracker refusals]
   (core-schema/validated [:map
                           [:handler ifn?]
                           [:tracker [:map [:state :any] [:salt :any]]]
                           [:refusals [:map-of :int :keyword]]]
                          {:handler handler
                           ;; its salt stays out of an exception
                           :tracker (if (:salt tracker)
                                      {:state true
                                       :salt true}
                                      tracker)
                           :refusals refusals}
                          "Parameters of wrap-security-events are invalid")
   (fn [req]
     (let [resp (handler req)]
       (when-let [kind (get refusals (:status resp))] (event! tracker kind req))
       resp))))
