(ns emogram.dev
  "Development: the web server plus an nREPL server, in one process (npm run serve:dev).
  The nREPL port is written to .nrepl-port, where editors and scripts/eval find it.
  Re-evaluating a function at the REPL changes the running server straight away."
  (:require [clojure.java.io :as io]
            [emogram.server.env :as env]
            [emogram.server.main :as main]
            [nrepl.server :as nrepl]))

(defonce ^:private repl-server (atom nil))

(defn -main [& _]
  (env/load-dotenv!)
  (let [port (some-> (env/get-env "NREPL_PORT") parse-long)
        s (nrepl/start-server :bind "127.0.0.1" :port (or port 0))
        port-file (io/file ".nrepl-port")]
    (reset! repl-server s)
    (spit port-file (:port s))
    (.addShutdownHook (Runtime/getRuntime)
                      (Thread. ^Runnable (fn [] (main/stop!) (nrepl/stop-server s) (io/delete-file port-file true))))
    (println (str "nREPL server on 127.0.0.1:" (:port s) " (written to .nrepl-port)"))
    (main/start!)
    @(promise)))
