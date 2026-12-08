# auto-core — Écarts

Écarts relevés entre le code et les exigences de `auto_core.sysreq`, à corriger avant R1.

Chaque écart décrit l'existant et sa source ; chaque écart restant a son issue.

## Anomalies

| Id | Constat | Source | Exigence concernée |
|----|---------|--------|--------------------|
| E-01 | L'environnement est une chaîne (`"production"`), lue dans la propriété système `env`. Les règles de journal comparent ce champ à un mot-clé (`:env :production`). Les deux règles par défaut de production ne s'appliquent donc jamais, quel que soit l'environnement. Décision : l'environnement est un mot-clé (`NomDEnvironnement = keyword`, archi) ; correctif = `env` rend un mot-clé, les règles ne changent pas. Issue #47. | `src/cljc/auto_core/env.cljc:env`, `src/cljc/auto_core/log/static_ns_level.cljc:filter-rules-by-env` | REQ-ENV-001, REQ-JRN-010 |
| E-03 | Le message joint à un journal d'exception ou de données est construit dans un `when` dont le résultat est jeté : seul l'objet est journalisé. Dans `be-log/log-data`, `level` n'est en plus pas dé-quoté. Issue #48. | `src/clj/auto_core/log/be_log.clj:log-exception, log-data`, `src/cljc/auto_core/log/fe_log.cljc:log-exception, log-data` | REQ-JRN-007 |
| E-04 | ~~En ClojureScript, une destination sans implémentation (les deux destinations de suivi d'erreurs) donne `nil` dans `juxt` : l'appel du journal échoue à l'exécution, sans signalement. En Clojure, elle est signalée à la compilation et écartée.~~ **Résolu** (issue #49) : les deux destinations de suivi d'erreurs sont retirées du registre et des règles ; une destination inconnue est signalée à la compilation et écartée, en clj comme en cljs, et un journal sans destination connue ne fait rien. | `src/cljc/auto_core/log/fe_log.cljc:logger-ids-to-logger-fns`, `src/cljc/auto_core/log/registry.cljc` | REQ-JRN-013 |
| E-06 | `add-default` décode sans le registre d'auto-core : un schéma qui utilise `:merge` lève `:malli.core/invalid-schema`. Issue #50. | `src/cljc/auto_core/schema.cljc:add-default` | REQ-SCH-004, REQ-SCH-007 |
| E-07 | `close-map-schema` ne ferme une map que si elle a une map de propriétés en deuxième position : `[:map [:a :int]]` reste ouverte. Issue #50. | `src/cljc/auto_core/schema.cljc:close-map-schema` | REQ-SCH-006 |
| E-09 | Les options passées à tempura sont mal nommées : `:default-local` au lieu de `:default-locale`, `:cache-locales` au lieu de `:cache-locales?`. Elles sont ignorées : la langue de repli est celle de tempura (`:en`), pas `:fr`. Le cache est toujours désactivé (`debug` vaut `true` en dur). La docstring de `make-translator` dit que le dernier dictionnaire a la plus faible priorité, alors que `deep-merge` lui donne la plus forte. Issue #51. | `src/cljc/auto_core/i18n/translator/tempura.cljc:create-opts, make-translator` | REQ-TRD-001 |
| E-11 | En ClojureScript, l'environnement vaut toujours `"dev"` : aucune valeur ne peut être donnée au lancement. Issue #47. | `src/cljc/auto_core/env.cljc:env` | REQ-ENV-001 |

## Écarts de portabilité

| Id | Constat | Source | Exigence concernée |
|----|---------|--------|--------------------|
| E-02 | Côté navigateur, les données d'un journal sont jointes par `str/join` sans mise en forme ; seul le serveur les passe à `pprint`. Issue #52. | `src/cljc/auto_core/log/print.cljs:log-fn`, `src/clj/auto_core/log/log4j2.clj:one-liner-print` | REQ-JRN-006 |
| E-08 | La file de taille fixe est un fichier `.clj` (`clojure.lang.PersistentQueue`) rangé dans `src/cljc` : elle n'existe pas en ClojureScript. Issue #53. | `src/cljc/auto_core/data/fixed_size_queue.clj` | REQ-DON-007, REQ-NFR-004 |
| E-10 | Le rapport des traductions manquantes compare l'ensemble des langues d'une clé aux langues attendues telles quelles : si elles sont données en vecteur, toutes les clés sont signalées. Issue #54. | `src/cljc/auto_core/i18n/missing_translation_report.cljc:key-with-missing-languages` | REQ-TRD-007 |
| E-15 | L'identifiant « impossible à deviner » est tiré par `clj-uuid/v4` côté clj (SecureRandom) mais par `cljs.core/random-uuid` côté cljs, qui s'appuie sur `Math.random` : non cryptographique, donc prévisible. Un jeton exposé généré dans le navigateur ne tient pas la promesse de non-prédictibilité. Issue #55. | `src/cljc/auto_core/uuid.cljc:unguessable` | REQ-IDT-002 |
| E-16 | ~~`merge-languages-map` fait l'intersection des langues de l'application et de celles d'auto-core (fr, en, pl) : une langue que seule l'application déclare est écartée en silence. La décision est désormais l'union (auto-core = jeu de base extensible).~~ **Résolu** : `merge-languages-map` fait l'union ; une langue que seule l'application déclare est gardée, avec sa description, et les langues de base restent enrichissables. | `src/cljc/auto_core/i18n/language.cljc:merge-languages-map, make-automaton-core-languages` | REQ-TRD-004, REQ-TRD-006 |

## Règles et dépendances

| Id | Constat | Source | Exigence concernée |
|----|---------|--------|--------------------|
| E-05 | ~~Trois règles de journal par défaut citent d'autres projets (`monorepo-app.*`, `auto-web.duplex.message-handler`, `auto-web.middleware.log-http`), une quatrième un espace de noms qui n'existe plus (`auto-core.adapters.edn-utils`).~~ **Résolu** : les quatre règles sont retirées ; chaque projet déclare les siennes avec `auto-core.log/declare-rules!`, appliquées avant les défauts d'auto-core. | `src/cljc/auto_core/log/static_ns_level.cljc:ns-rules` | REQ-JRN-015 |
| E-12 | ~~`echo.actions`/`action-printers` (affichage d'actions parallèles, REPL/compilation) n'étaient utilisés par aucun code d'auto-core : outillage de build. Décision (option C) : retirés d'auto-core — REQ-AFF-006, REQ-AFF-007 et AC-014-03 supprimés. Reste la seule différence de nom du formateur (`auto-build.code.formatter` vs `auto-core.os.formatter`), admise (« au nom d'espace de noms près », REQ-NFR-005).~~ **Résolu** : le formateur est renommé `auto-core.code.formatter`, comme dans auto-build ; les copies ne diffèrent plus que par le préfixe. | `src/clj/auto_core/echo.clj` | REQ-NFR-005 |
| E-13 | ~~Aucun contrôle des vulnérabilités publiées ne couvre les dépendances Clojure : Dependabot ne suit que npm et les actions GitHub, `bb deps` met à jour sans auditer. Décision (option A) : ajouter un audit OSV des dépendances Clojure en CI (issue #46), mécanique à remonter au socle.~~ **Résolu** : `bb vulns` audite en CI, à chaque push, toutes les dépendances Maven contre OSV.dev ; une vulnérabilité critique, haute ou sans gravité connue le fait échouer, sauf avis accepté dans `vulns-ignore.edn`. Son premier passage a trouvé trois vulnérabilités hautes de `jackson-core` 2.8.7, apporté avec tout le compilateur ClojureScript par `colossal-squuid` : ce compilateur est exclu de ses dépendances. | `.github/dependabot.yml`, `.github/workflows/dependencies.yml` | REQ-NFR-010 |
| E-14 | ~~`http-kit` et `lambdaisland/uri` restent déclarés dans `deps.edn`, alors qu'aucun code ne les utilise depuis le retrait de l'HTTP.~~ **Résolu** : les deux dépendances ont été retirées de `deps.edn`. | `deps.edn` | REQ-NFR-011 |
