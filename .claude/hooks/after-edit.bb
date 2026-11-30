#!/usr/bin/env bb
;; Claude Code PostToolUse hook, after Edit or Write. For a Clojure or ClojureScript file:
;; 1. lints it with clj-kondo (which also catches unbalanced brackets);
;; 2. if it's server code (.clj/.cljc) and `npm run serve:dev` is running, loads it into that
;;    REPL, so the running server has the change and compile errors show up straight away.
;;    The browser app needs nothing here: `npm run dev` (shadow-cljs watch) reloads .cljs itself.
;; Problems go to stderr with exit code 2, which Claude Code shows to Claude.
(require '[babashka.process :refer [shell]]
         '[cheshire.core :as json]
         '[clojure.string :as str])

(let [input (json/parse-string (slurp *in*) true)
      file (or (get-in input [:tool_input :file_path]) (get-in input [:tool_response :filePath]))
      root (or (System/getenv "CLAUDE_PROJECT_DIR") ".")
      run (fn [& args] (apply shell {:dir root :in "" :out :string :err :string :continue true} args))]
  (when (and file (re-find #"\.(clj|cljs|cljc|edn|bb)$" file) (.isFile (java.io.File. file)))
    (let [problems (transient [])
          lint (run "node_modules/.bin/clj-kondo" "--lint" file)]
      (when-not (zero? (:exit lint))
        (conj! problems (str "clj-kondo found problems in " file ":\n" (str/trim (:out lint)))))
      (when (and (zero? (:exit lint))
                 (re-find #"\.(clj|cljc)$" file)
                 (re-find #"/(src|dev|test)/" file)
                 (.isFile (java.io.File. root ".nrepl-port")))
        (let [r (run "bb" "scripts/eval" (str "(do (load-file " (pr-str file) ") :loaded)"))]
          ;; Exit 2 means the REPL isn't reachable (e.g. a stale .nrepl-port): nothing to report.
          (when (= 1 (:exit r))
            (conj! problems (str "Loading " file " into the running server REPL failed:\n"
                                 (str/trim (str (:out r) (:err r))))))))
      (let [problems (persistent! problems)]
        (when (seq problems)
          (binding [*out* *err*] (println (str/join "\n\n" problems)))
          (System/exit 2))))))
