(ns user
  "REPL helpers, loaded in development (the :dev alias).

    (go)        start the web server
    (stop)      stop it
    (reset)     reload changed namespaces from disk, then start again
    (run-tests) the server's unit tests"
  (:require [clojure.java.io :as io]
            [clojure.test :as t]
            [clojure.tools.namespace.find :as find]
            [clojure.tools.namespace.repl :as tn]))

;; Only the JVM code: src also holds the browser app's ClojureScript, which tools.namespace
;; skips anyway (it reads .clj and .cljc here).
(tn/set-refresh-dirs "src/emogram/server" "src/emogram/gram" "dev/emogram" "test/emogram/server")

(defn go []
  ((requiring-resolve 'emogram.server.env/load-dotenv!))
  ((requiring-resolve 'emogram.server.main/start!)))

(defn stop [] ((requiring-resolve 'emogram.server.main/stop!)))

(defn reset []
  (stop)
  (tn/refresh :after 'user/go))

(defn run-tests []
  (let [nss (find/find-namespaces-in-dir (io/file "test/emogram/server"))]
    (apply require nss)
    (apply t/run-tests nss)))
