(ns auto-core.web.ops.security-events-test
  (:require
   [auto-core.web.domain.security-events :as events]
   [auto-core.web.ops.security-events    :as sut]
   [clojure.test                         :refer [deftest is testing]]))

(defn- eventually
  "`(pred)` once it holds, or after 5 s: an alert goes on its own thread, whose start may be late on a busy
  machine."
  [pred]
  (loop [waited 0]
    (cond
      (pred) true
      (<= 5000 waited) false
      :else (do (Thread/sleep 20) (recur (+ waited 20))))))

(def ^:private thresholds
  {:honeypot {:max 20
              :window-ms (* 10 60 1000)}
   :rate-limit {:max 200
                :window-ms (* 10 60 1000)}})

(deftest the-source-is-never-logged-in-clear-test
  (let [t (sut/tracker {:thresholds thresholds})
        h (sut/source-hash t "203.0.113.7")]
    (is (re-matches #"[0-9a-f]{12}" h))
    (is (= h (sut/source-hash t "203.0.113.7")) "the same source, the same hash, within a run")
    (is (not= h (sut/source-hash t "203.0.113.8")))
    (is (not= h (sut/source-hash (sut/tracker {:thresholds thresholds}) "203.0.113.7"))
        "another tracker, another salt")))

(deftest event-counts-and-alerts-once-test
  (let [alerts (atom [])
        t (sut/tracker {:thresholds thresholds
                        :clock (constantly 1000)
                        :alert! (fn [s text] (swap! alerts conj [s text]))})]
    (dotimes [_ 25]
      (sut/event! t
                  :honeypot
                  {:remote-addr "10.0.0.1"
                   :uri "/contact"}
                  "contact"))
    (is (= 25 (sut/event-count t :honeypot)))
    (is (eventually #(seq @alerts)))
    (Thread/sleep 100)
    (is (= 1 (count @alerts)) "one alert only")
    (is (= "Alerte de sécurité : honeypot" (ffirst @alerts)))))

(deftest oversized-requests-are-events-test
  (let [t (sut/tracker {:thresholds {:oversized-request {:max 50
                                                         :window-ms 60000}}})
        h (sut/wrap-security-events (fn [_] {:status 431}) t)]
    (h {:remote-addr "10.0.0.2"
        :uri "/"})
    (is (= 1 (sut/event-count t :oversized-request)))))

(deftest the-source-is-the-one-the-proxy-saw-test
  (let [tracker (sut/tracker {:thresholds {:honeypot {:max 100
                                                      :window-ms 60000}}})
        sources #(map :source (get-in @(:state tracker) [:events :honeypot]))
        event (fn [forwarded]
                (sut/event! tracker
                            :honeypot
                            {:request-method :post
                             :uri "/contact"
                             :remote-addr "10.0.0.1"
                             :headers {"x-forwarded-for" forwarded}}))]
    (event "1.1.1.1, 203.0.113.9")
    (event "2.2.2.2, 203.0.113.9")
    (event "1.1.1.1, 203.0.113.10")
    (let [[a b c] (sources)]
      (is (= a b) "an address the client writes first does not change the source")
      (is (not= a c)))
    (is (= ["POST /contact"]
           (distinct (map :entry (get-in @(:state tracker) [:events :honeypot])))))))

(deftest the-event-hook-test
  (let [seen (atom [])
        t (sut/tracker {:thresholds thresholds
                        :on-event! (fn [kind req] (swap! seen conj [kind (:uri req)]))})]
    (sut/event! t
                :honeypot
                {:remote-addr "10.0.0.1"
                 :uri "/contact"
                 :user-id "u-42"})
    (is (= [[:honeypot "/contact"]] @seen) "the hook is called with the kind and the request")
    (is (= 1 (sut/event-count t :honeypot))))
  (let [t (sut/tracker {:thresholds thresholds
                        :on-event! (fn [_ _] (throw (ex-info "storage down" {})))})]
    (sut/event! t :honeypot {:uri "/"})
    (is (= 1 (sut/event-count t :honeypot)) "a failing hook never loses the event")))

(defn- logged
  "The lines written for the log while `f` runs."
  [f]
  (let [lines (atom [])
        log-line events/log-line]
    (with-redefs [events/log-line (fn [& args]
                                    (let [line (apply log-line args)]
                                      (swap! lines conj line)
                                      line))]
      (f))
    @lines))

(deftest the-user-is-logged-only-when-given-test
  (let [req {:request-method :post
             :uri "/admin"
             :remote-addr "10.0.0.1"
             :user-id "u-42"}
        line (fn [opts req] (first (logged #(sut/event! (sut/tracker opts) :csrf req "token"))))]
    (is
     (re-matches
      #"security-event kind=csrf source=[0-9a-f]{12} method=post uri=/admin user=u-42 detail=token"
      (line {:user-fn :user-id} req)))
    (is (re-matches
         #"security-event kind=csrf source=[0-9a-f]{12} method=post uri=/admin detail=token"
         (line {} req))
        "an application that does not ask for it logs no identifier")
    (is (= (count (line {} req)) (count (line {:user-fn :user-id} (dissoc req :user-id))))
        "nobody signed in")
    (is (re-find #" user=u_uri=/fake detail=token$"
                 (line {:user-fn (constantly "u\nuri=/fake")} req))
        "an identifier cannot write another field nor another line"))
  (testing "never in the alert"
    (let [alerts (atom [])
          t (sut/tracker {:thresholds {:csrf {:max 0
                                              :window-ms 60000}}
                          :user-fn (constantly "u-42")
                          :alert! (fn [s text] (swap! alerts conj (str s text)))})]
      (sut/event! t :csrf {:uri "/admin"})
      (is (eventually #(seq @alerts)))
      (is (not (re-find #"u-42" (first @alerts))))))
  (testing "a failing user-fn never loses the event"
    (let [t (sut/tracker {:user-fn (fn [_] (throw (ex-info "session unreadable" {})))})]
      (sut/event! t :csrf {:uri "/admin"})
      (is (= 1 (sut/event-count t :csrf))))))

(deftest a-kind-without-threshold-is-counted-never-alerted-test
  (let [alerts (atom 0)
        t (sut/tracker {:thresholds thresholds
                        :clock (constantly 1000)
                        :alert! (fn [_ _] (swap! alerts inc))})]
    (dotimes [_ 50] (sut/event! t :rejected-request {:uri "/"}))
    (Thread/sleep 100)
    (is (= 50 (sut/event-count t :rejected-request)))
    (is (zero? @alerts))))

(deftest generic-refusals-are-events-test
  (let [t (sut/tracker {:thresholds {}})
        respond (fn [status]
                  ((sut/wrap-security-events (fn [_] {:status status})
                                             t
                                             (merge events/default-refusals
                                                    events/generic-refusals))
                   {:uri "/"}))]
    (run! respond [400 401 403 404 200])
    (is (= [1 1 1]
           (map #(sut/event-count t %) [:rejected-request :authentication-failure :access-refused]))
        "400, 401 and 403 when the site asks; a 404 or a 200 is no event"))
  (let [t (sut/tracker {:thresholds {}})]
    ((sut/wrap-security-events (fn [_] {:status 403}) t) {:uri "/"})
    (is (zero? (sut/event-count t :access-refused)) "by default, only the oversized requests")))

(deftest the-journal-of-an-application-test
  (let [journal (atom {})
        t (sut/tracker {:clock (constantly 3600000)
                        :journal journal
                        :user-fn :user-id
                        :entry-fn (constantly "(unknown)")})
        req {:request-method :post
             :uri "/invented-by-a-scanner"
             :remote-addr "203.0.113.7"
             :user-id "u-42"}
        line {:at 3600000
              :kind "csrf"
              :source (sut/source-hash t "203.0.113.7")
              :method "post"
              :entry "(unknown)"
              :user "u-42"
              :detail "token"}
        stored (atom {})
        store! #(swap! stored (partial merge-with +) %)]
    (dotimes [_ 3] (sut/event! t :csrf req "token"))
    (sut/flush-journal! journal (fn [_] (throw (ex-info "database down" {}))))
    (sut/event! t :csrf req "token")
    (sut/flush-journal! journal store!)
    (is (= {line 4} @stored) "one line, no address in it, nothing lost while the storage was down")
    (sut/flush-journal! journal (fn [_] (throw (ex-info "called for nothing" {}))))
    (sut/event! t :csrf req "token")
    (sut/flush-journal! journal store!)
    (is (= {line 5} @stored)))
  (testing "a failing :entry-fn never loses the event"
    (let [t (sut/tracker {:journal (atom {})
                          :entry-fn (fn [_] (throw (ex-info "no name" {})))})]
      (sut/event! t :csrf {:uri "/"})
      (is (= 1 (sut/event-count t :csrf)))))
  (is (thrown? Exception (sut/tracker {:journal {}})) "an atom, or nothing"))
