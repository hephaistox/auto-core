#!/usr/bin/env bb
;; `bb vulns`: fails when a dependency of auto-core has a known vulnerability of critical or high severity
;; (REQ-NFR-010).
;;
;; Every Maven dependency of auto-core, transitive ones included, is what a project inherits from it: each is looked
;; up in OSV.dev, which gathers the GitHub, NVD and ecosystem advisories. Public, no token needed. An advisory's
;; severity is the one of its database (GitHub: LOW, MODERATE, HIGH, CRITICAL); an advisory with no severity is
;; treated as blocking, to be reviewed.
;;
;; An advisory accepted after review goes in vulns-ignore.edn, with its reason: it is then reported, not failed on.

(ns vulns
  (:require
   [babashka.http-client :as http]
   [babashka.process     :refer [shell]]
   [cheshire.core        :as json]
   [clojure.edn          :as edn]))

(def ignored (edn/read-string (slurp "vulns-ignore.edn")))

(def blocking-severities #{"CRITICAL" "HIGH"})

(defn maven-deps
  "[[\"group:artifact\" version] ...] of auto-core's dependencies, transitive ones included."
  []
  (->> (:out (shell {:out :string} "clojure -X:deps list :format :edn"))
       edn/read-string
       (keep (fn [[lib {:keys [mvn/version]}]]
               (when version [(str (or (namespace lib) (name lib)) ":" (name lib)) version])))
       (sort-by first)))

(defn osv-ids
  "For each dependency, the ids of the advisories OSV.dev knows for its version."
  [deps]
  (let [resp (http/post "https://api.osv.dev/v1/querybatch"
                        {:headers {"Content-Type" "application/json"}
                         :body (json/generate-string {:queries (for [[n v] deps]
                                                                 {:package {:ecosystem "Maven"
                                                                            :name n}
                                                                  :version v})})})]
    (map (fn [dep {:strs [vulns]}] [dep (mapv #(get % "id") vulns)])
         deps
         (get (json/parse-string (:body resp)) "results"))))

(defn advisory
  "Summary and severity of the advisory `id`; severity is nil when the advisory states none."
  [id]
  (let [vuln (-> (http/get (str "https://api.osv.dev/v1/vulns/" id))
                 :body
                 json/parse-string)]
    {:summary (get vuln "summary")
     :severity (get-in vuln ["database_specific" "severity"])}))

(let [deps (maven-deps)
      found (for [[[n v] ids] (osv-ids deps)
                  id ids]
              (merge {:dep (str n " " v)
                      :id id}
                     (advisory id)))
      accepted (filter #(contains? ignored (:id %)) found)
      reviewed (remove #(contains? ignored (:id %)) found)
      blocking (filter #(or (nil? (:severity %)) (blocking-severities (:severity %))) reviewed)
      minor (remove (set blocking) reviewed)]
  (println (count deps) "Maven dependencies checked against OSV.dev")
  (doseq [{:keys [dep id]} accepted] (println "  accepted" id "in" dep "-" (get ignored id)))
  (doseq [{:keys [dep id severity summary]} minor]
    (println "  minor" id "in" dep (str "(" severity ")") "-" summary))
  (doseq [{:keys [dep id severity summary]} blocking]
    (println "  VULNERABLE" id "in" dep (str "(" (or severity "no severity") ")") "-" summary))
  (when (seq blocking)
    (println
     "Known vulnerabilities, critical, high or of unknown severity: update the dependency, or accept the advisory in vulns-ignore.edn")
    (System/exit 1))
  (println "No known critical or high vulnerability"))
