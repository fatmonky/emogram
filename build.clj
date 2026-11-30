(ns build
  "Builds target/emogram.jar: the server and admin commands, ahead-of-time compiled.
  The browser app is built separately by shadow-cljs into public/js."
  (:require [clojure.tools.build.api :as b]))

(def ^:private class-dir "target/classes")
(def jar-file "target/emogram.jar")

(defn uber [_]
  (b/delete {:path "target"})
  (let [basis (b/create-basis {:project "deps.edn"})]
    (b/copy-dir {:src-dirs ["resources"] :target-dir class-dir})
    (b/compile-clj {:basis basis :ns-compile '[emogram.server.main] :class-dir class-dir})
    (b/uber {:class-dir class-dir :uber-file jar-file :basis basis :main 'emogram.server.main})
    (println "Built" jar-file)))
