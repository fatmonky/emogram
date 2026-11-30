#!/usr/bin/env bb
;; Claude Code Stop hook. When Clojure or ClojureScript files have uncommitted changes, runs
;; `npm run lint` and `npm test` (the browser app's and the server's unit tests) before Claude
;; finishes. If they fail, Claude is told why (exit code 2) and carries on to fix them.
;; A passing run is remembered (.claude/.checks-passed), so unchanged files aren't re-checked.
;; The end-to-end tests are slower and stay a manual step (npm run test:e2e).
(require '[babashka.process :refer [shell]]
         '[cheshire.core :as json]
         '[clojure.java.io :as io]
         '[clojure.string :as str])
(import '(java.security MessageDigest))

(defn- sha256 [^bytes bs]
  (apply str (map #(format "%02x" %) (.digest (MessageDigest/getInstance "SHA-256") bs))))

(let [input (json/parse-string (slurp *in*) true)
      root (or (System/getenv "CLAUDE_PROJECT_DIR") ".")
      run (fn [& args] (apply shell {:dir root :in "" :out :string :err :string :continue true} args))
      changed (->> (str/split-lines (:out (run "git" "status" "--porcelain" "--untracked-files=all")))
                   (map #(str/trim (subs % (min 3 (count %)))))
                   (map #(last (str/split % #" -> ")))
                   (filter #(re-find #"\.(clj|cljs|cljc|edn)$" %))
                   sort)
      stamp (io/file root ".claude" ".checks-passed")]
  ;; Already blocked once this turn: let Claude stop rather than loop.
  (when (and (not (:stop_hook_active input)) (seq changed))
    (let [fingerprint (sha256 (.getBytes (str/join "\n" (for [f changed
                                                               :let [file (io/file root f)]]
                                                           (str f "\n" (when (.isFile file) (slurp file)))))
                                         "UTF-8"))]
      (when-not (and (.isFile stamp) (= fingerprint (str/trim (slurp stamp))))
        (let [failed (some (fn [cmd]
                             (let [r (apply run cmd)]
                               (when-not (zero? (:exit r))
                                 [(str/join " " cmd) (str (:out r) (:err r))])))
                           [["npm" "run" "lint"] ["npm" "test"]])]
          (if-let [[cmd output] failed]
            (do (binding [*out* *err*]
                  (println (str "`" cmd "` failed. Fix this before finishing:\n"
                                (str/join "\n" (take-last 60 (str/split-lines output))))))
                (System/exit 2))
            (spit stamp fingerprint)))))))
