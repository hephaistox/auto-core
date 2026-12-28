(ns auto-core.web.domain.security-journal
  "The security journal an application keeps in its database, for the 12 months a host's log does not last
  (socle:REQ-JRN-005): pure functions, the same on every platform.

  Events alike within an hour make one line with a count: `{{:at :kind :source :method :entry :user :detail} n}`,
  `:at` the start of the hour, in ms. A day (UTC) opens at most `max-lines` lines, so an attack cannot fill the database: past
  them, an event adds to one line of its kind, dated from the start of the day, which says nothing else.

  The journal is `{:lines .. :day .. :opened .. :hour .. :seen ..}`; `{}` to start with. The bound holds for each
  run of each server.")

(def default-max-lines "Lines a day opens at most, but the one of each kind past them." 500)

(def ^:private hour-ms (* 60 60 1000))
(def ^:private day-ms (* 24 hour-ms))

(defn- start [now unit] (* unit (quot now unit)))

(defn add
  "`journal` with an event at `now`, `{:kind :source :method :entry :user :detail}`. Pure."
  [{:keys [day opened hour seen]
    :as journal}
   max-lines
   now
   event]
  (let [today (start now day-ms)
        this-hour (start now hour-ms)
        opened (if (= day today) opened 0)
        ;; a line already handed to the storage is still open until the end of its hour
        seen (if (= hour this-hour) seen #{})
        line (assoc event :at this-hour)
        known? (contains? seen line)
        room? (or known? (< opened max-lines))]
    (-> journal
        (assoc :day today
               :hour this-hour
               :opened (if (and room? (not known?)) (inc opened) opened)
               :seen (if room? (conj seen line) seen))
        (update-in [:lines
                    (if room?
                      line
                      {:at today
                       :kind (:kind event)})]
                   (fnil inc 0)))))

(defn put-back
  "`journal` with the `lines` its storage could not take."
  [journal lines]
  (update journal :lines #(merge-with + % lines)))
