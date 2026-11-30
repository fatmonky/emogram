(ns emogram.server.env
  "Settings from the environment. In development they can also come from .env.local, which
  never overrides a variable that is already set."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]))

(defonce ^:private dotenv (atom {}))

(defn parse-dotenv
  "KEY=value lines as a map. Skips comments and blank lines; strips matching quotes."
  [text]
  (into {} (for [line (str/split-lines text)
                 :let [line (str/trim line)
                       [_ k v] (re-matches #"([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)" line)]
                 :when (and k (not (str/starts-with? line "#")))]
             [k (str/replace v #"^(['\"])(.*)\1$" "$2")])))

(defn load-dotenv!
  ([] (load-dotenv! ".env.local"))
  ([path]
   (let [f (io/file path)]
     (reset! dotenv (if (.isFile f) (parse-dotenv (slurp f)) {})))))

(defn get-env
  "An environment variable, then .env.local; `default` when neither is set or it's blank."
  ([k] (get-env k nil))
  ([k default]
   (let [v (or (System/getenv k) (get @dotenv k))]
     (if (str/blank? v) default v))))

(defn production? [] (= "production" (get-env "APP_ENV")))

(defn cookie-secure?
  "Secure (HTTPS-only) cookies in production. COOKIE_SECURE=false allows a production build
  over plain http, e.g. the Docker image on a laptop."
  []
  (if-let [v (get-env "COOKIE_SECURE")] (not= v "false") (production?)))

(defn researcher-signup?
  "Whether anyone can create a Researcher account on the sign-up page. On unless
  RESEARCHER_SIGNUP=off; with it off, Researchers are created with `create-researcher`."
  []
  (not (#{"off" "false" "closed" "no" "0"} (some-> (get-env "RESEARCHER_SIGNUP") str/lower-case))))
