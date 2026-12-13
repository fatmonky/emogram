(ns emogram.server.main
  "The Emogram web server (Jetty, through Ring): the JSON API under /api, the built browser
  app and its files from public/, and the app's page for every other address.

    java -jar emogram.jar             starts the server on PORT (default 3000)
    java -jar emogram.jar <command>   runs an admin command (see emogram.server.cli)"
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [emogram.server.api :as api]
            [emogram.server.cli :as cli]
            [emogram.server.db :as db]
            [emogram.server.env :as env]
            [emogram.server.http :as http]
            [emogram.server.json :as json]
            [emogram.server.retention :as retention]
            [ring.adapter.jetty :as jetty])
  (:import (java.io File)
           (org.eclipse.jetty.server Server))
  (:gen-class))

(defn- public-dir ^File [] (.getCanonicalFile (io/file "public")))

;; ---------- Routing ----------

(defn match-route
  "[handler params] for a method and path, or nil."
  [routes method path]
  (let [segs (str/split path #"/" -1)]
    (some (fn [[m pattern handler]]
            (when (= m method)
              (let [psegs (str/split pattern #"/" -1)]
                (when (= (count psegs) (count segs))
                  (when-let [params (reduce (fn [acc [ps s]]
                                              (cond
                                                (str/starts-with? ps ":") (assoc acc (keyword (subs ps 1)) (http/decode-component s))
                                                (= ps s) acc
                                                :else (reduced nil)))
                                            {} (map vector psegs segs))]
                    [handler params])))))
          routes)))

;; ---------- Responses ----------

(def ^:private security-headers
  {"X-Content-Type-Options" "nosniff"
   "X-Frame-Options" "DENY"
   ;; Invite links carry their token in the address; don't pass it on to other sites.
   "Referrer-Policy" "same-origin"})

(def ^:private csp
  (str "default-src 'self'; img-src 'self' data: blob:; style-src 'self' 'unsafe-inline'; "
       "font-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'"))

(defn- finish
  "Adds the security headers, and writes a map or vector body as JSON."
  [{:keys [status headers body]}]
  (let [json? (or (map? body) (vector? body))]
    {:status (or status 200)
     :headers (merge security-headers
                     (when json? {"Content-Type" "application/json; charset=utf-8" "Cache-Control" "no-store"})
                     headers)
     :body (if json? (json/write body) body)}))

(def ^:private content-types
  {"js" "text/javascript; charset=utf-8" "css" "text/css; charset=utf-8" "woff2" "font/woff2"
   "ico" "image/x-icon" "svg" "image/svg+xml" "png" "image/png" "json" "application/json" "map" "application/json"})

(defn- extension [^File f] (second (re-find #"\.([^.]+)$" (.getName f))))

(defonce ^:private hashes (atom {}))

(defn- content-hash
  "A short hash of a file's content, remembered until the file changes."
  [^File f]
  (let [k [(str f) (.lastModified f) (.length f)]]
    (or (get @hashes k)
        (let [digest (.digest (java.security.MessageDigest/getInstance "SHA-256")
                              (java.nio.file.Files/readAllBytes (.toPath f)))
              h (subs (apply str (map #(format "%02x" (bit-and % 0xff)) digest)) 0 12)]
          (swap! hashes assoc k h)
          h))))

(defn- public-file
  "The file under public/ for a URL path, or nil (also for anything outside public/)."
  ^File [url-path]
  (let [root (public-dir)
        file (try (.getCanonicalFile (io/file root (str/replace (http/decode-component url-path) #"^/+" "")))
                  (catch Exception _ nil))]
    (when (and file
               (str/starts-with? (str file) (str root File/separator))
               (not= "index.html" (.getName file))
               (.isFile file))
      file)))

(defn versioned
  "A URL path for a file under public/ with its content hash as ?v=, so it can be cached for
  good and a new version gets a new address. The path as it is if there's no such file."
  [url-path]
  (if-let [f (public-file url-path)]
    (str url-path "?v=" (content-hash f))
    url-path))

(defn- image-versions
  "The front page's images and their hashes, \"name:hash\" separated by spaces, for the
  browser app to build versioned image addresses."
  []
  (let [dir (io/file (public-dir) "images")]
    (->> (.listFiles dir)
         (filter #(.isFile ^File %))
         (sort-by #(.getName ^File %))
         (map #(str (.getName ^File %) ":" (content-hash %)))
         (str/join " "))))

(def ^:private forever "public, max-age=31536000, immutable")

(defn- static-file
  "A response for a file under public/, or nil. A file asked for by its current ?v= hash, a
  hashed script or a font never changes, so it's cached for good; anything else is checked
  each time, and answers 304 when the browser's copy (by ETag) is current."
  [url-path query-string req]
  (when-let [file (public-file url-path)]
    (let [h (content-hash file)
          etag (str "\"" h "\"")
          v (second (re-find #"(?:^|&)v=([^&]*)" (or query-string "")))
          headers {"Content-Type" (get content-types (extension file) "application/octet-stream")
                   "ETag" etag
                   "Cache-Control" (if (or (= v h) (re-find #"/(js/main\.[0-9A-F]{8,}\.js|fonts/)" url-path))
                                     forever
                                     "no-cache")}]
      (if (= etag (http/header req "if-none-match"))
        {:status 304 :headers headers :body ""}
        {:status 200 :headers headers :body file}))))

(defn- script-name
  "The browser app's script. Release builds have a content-hashed name, read from the manifest."
  []
  (let [manifest (io/file (public-dir) "js" "manifest.edn")]
    (or (when (.isFile manifest)
          (second (re-find #":output-name \"([^\"]+)\"" (slurp manifest))))
        "main.js")))

(defn- page-response []
  (let [script (script-name)]
    {:status 200
     :headers (cond-> {"Content-Type" "text/html; charset=utf-8" "Cache-Control" "no-cache"}
                ;; A development build of the browser app (main.js) loads code over a websocket
                ;; and evals it, which the CSP would block. Release builds are content-hashed.
                (not= script "main.js") (assoc "Content-Security-Policy" csp))
     :body (str "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\">"
                "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
                "<title>Emogram</title><meta name=\"description\" content=\"Emotional seismograms, filled in at your own pace.\">"
                "<link rel=\"icon\" href=\"" (versioned "/favicon.ico") "\" sizes=\"32x32\">"
                "<link rel=\"icon\" href=\"" (versioned "/favicon.svg") "\" type=\"image/svg+xml\">"
                "<link rel=\"apple-touch-icon\" href=\"" (versioned "/apple-touch-icon.png") "\">"
                "<link rel=\"stylesheet\" href=\"" (versioned "/styles.css") "\">"
                "</head><body><div id=\"app\" data-images=\"" (image-versions) "\"></div>"
                "<script src=\"/js/" script "\"></script></body></html>")}))

;; ---------- Requests ----------

(defn- same-origin?
  "Changes must come from Emogram's own pages. Browsers send Origin on every cross-site
  request that could change something; with SameSite=Lax cookies this also guards against CSRF."
  [req]
  (let [o (http/header req "origin")]
    (or (nil? o)
        (let [host (or (http/header req "x-forwarded-host") (http/header req "host"))]
          (= o (str (if (str/starts-with? o "https:") "https" "http") "://" host))))))

(defn- error-response [e]
  (let [{:keys [status error redirect]} (ex-data e)]
    (if status
      (http/json status (cond-> {:error error} redirect (assoc :redirect redirect)))
      (do (binding [*out* *err*]
            (println "Request failed:" (ex-message e))
            (.printStackTrace ^Throwable e))
          (http/json 500 {:error "Something went wrong. Please try again."})))))

(defn- api-request [{:keys [request-method uri headers] :as req}]
  (if-let [[handler params] (match-route api/routes request-method uri)]
    (cond
      (and (not= request-method :get) (not (same-origin? req)))
      (http/json 403 {:error "That request didn't come from Emogram."})

      (and (#{:post :put :delete} request-method)
           (not (str/starts-with? (get headers "content-type" "") "application/json")))
      (http/json 415 {:error "Send JSON."})

      :else
      (let [body (if (= request-method :get) "" (http/read-body req))]
        (handler (assoc req :params params :body (http/parse-json-body body)))))
    (http/json 404 {:error "Not found."})))

(defn handle
  "The Ring handler for every request."
  [{:keys [request-method uri query-string] :as req}]
  (finish
   (try
     (cond
       (str/starts-with? uri "/api/") (api-request req)
       (not (#{:get :head} request-method)) (http/json 405 {:error "Not allowed."})
       :else (or (static-file uri query-string req) (page-response)))
     (catch Exception e (error-response e)))))

;; ---------- Starting and stopping ----------

(defonce ^:private server (atom nil))

(defn start!
  "Starts the server (stopping one already running). Returns the Jetty server."
  ([] (start! {}))
  ([{:keys [port host]}]
   (when-let [^Server s @server] (.stop s))
   (let [port (or port (parse-long (env/get-env "PORT" "3000")))
         ;; HOST is optional; by default listen on every address (IPv4 and IPv6).
         host (or host (env/get-env "HOST"))
         ;; Through the var, so re-evaluating `handle` at the REPL takes effect straight away.
         s (jetty/run-jetty #'handle {:port port :host host :join? false :send-server-version? false})]
     (reset! server s)
     (retention/start!)
     (println (str "Emogram is running on http://localhost:" port))
     s)))

(defn stop! []
  (retention/stop!)
  (when-let [^Server s @server]
    (.stop s)
    (reset! server nil))
  (db/close!))

(defn -main [& args]
  (if (seq args)
    (let [code (cli/run args)]
      (shutdown-agents)
      (System/exit code))
    (do (env/load-dotenv!)
        (.addShutdownHook (Runtime/getRuntime) (Thread. ^Runnable stop!))
        (.join ^Server (start!)))))
