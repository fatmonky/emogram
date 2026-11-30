(ns emogram.server.db
  "Postgres through next.jdbc and a HikariCP pool. Queries are plain SQL with ? parameters.
  Rows come back as maps with kebab-case keyword keys. Read the jsonb columns with
  `stickies` and `sticky-colors`."
  (:require [clojure.string :as str]
            [emogram.server.env :as env]
            [emogram.server.json :as json]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs])
  (:import (com.zaxxer.hikari HikariConfig HikariDataSource)
           (java.net URI URLDecoder)
           (java.nio.charset StandardCharsets)
           (org.postgresql.util PGobject)))

(defn- decode [s] (some-> s (URLDecoder/decode StandardCharsets/UTF_8)))

(defn jdbc-settings
  "A postgres:// URL (as libpq and node-postgres take it) as {:url :user :password} for JDBC.
  Strings are sent untyped (stringtype=unspecified), so Postgres reads a uuid parameter as a
  uuid, as it does for psql."
  [database-url]
  (let [uri (URI. database-url)
        [user password] (some-> (.getRawUserInfo uri) (str/split #":" 2))
        port (if (pos? (.getPort uri)) (.getPort uri) 5432)
        query (.getRawQuery uri)]
    {:url (str "jdbc:postgresql://" (.getHost uri) ":" port (.getRawPath uri)
               "?" (when query (str query "&")) "stringtype=unspecified")
     ;; Like psql, default to the operating-system user.
     :user (or (decode user) (System/getProperty "user.name"))
     :password (decode password)}))

(defonce ^:private pool (atom nil))

(defn- make-pool ^HikariDataSource []
  (let [url (env/get-env "DATABASE_URL")
        _ (when-not url (throw (ex-info "DATABASE_URL is not set. Copy .env.example to .env.local." {})))
        {:keys [url user password]} (jdbc-settings url)]
    (HikariDataSource.
     (doto (HikariConfig.)
       (.setJdbcUrl url)
       (.setUsername user)
       (.setPassword password)
       (.setMaximumPoolSize 10)
       (.setPoolName "emogram")))))

(defn- the-pool [] (or @pool (swap! pool #(or % (make-pool)))))

(defn close! [] (when-let [^HikariDataSource p @pool] (reset! pool nil) (.close p)))

(def ^:private opts
  {:builder-fn rs/as-unqualified-modified-maps
   :label-fn #(str/replace % "_" "-")})

(defn query
  "Runs SQL and returns the rows. Inside `transaction`, pass its connection first."
  ([sql] (query sql []))
  ([sql params] (query (the-pool) sql params))
  ([conn sql params] (jdbc/execute! conn (into [sql] params) opts)))

(defn query-one [& args] (first (apply query args)))

(defn transaction
  "Calls (f tx) inside a transaction, which rolls back if f throws. Use (query tx sql params) in f."
  [f]
  (jdbc/with-transaction [tx (the-pool)] (f tx)))

(defn- json-value [v] (if (instance? PGobject v) (.getValue ^PGobject v) v))

(defn stickies "A jsonb Stickies value as Clojure maps." [v]
  (if-let [s (json-value v)] (json/read s) []))

(defn sticky-colors "A jsonb colour map as {sticky-id colour}, with the ids as strings." [v]
  (if-let [s (json-value v)] (json/read s :string-keys) {}))

(defn uuid-string? [s]
  (and (string? s) (boolean (re-matches #"(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}" s))))
