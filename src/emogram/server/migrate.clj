(ns emogram.server.migrate
  "Applies the SQL migrations in drizzle/ that haven't run yet. Safe to run on every start.

  The folder name and the tracking table (drizzle.__drizzle_migrations) come from the first
  version of Emogram, which used Drizzle. This runner keeps the same rules, so a database
  made by any earlier version carries on without being touched:
  - drizzle/meta/_journal.json lists the migrations in order, each with a `when` timestamp;
  - a migration runs when its `when` is later than the newest one recorded;
  - its statements are split on `--> statement-breakpoint`;
  - it's recorded with the SHA-256 of its SQL and its `when`."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [emogram.server.db :as db]
            [emogram.server.json :as json])
  (:import (java.nio.charset StandardCharsets)
           (java.security MessageDigest)
           (java.util HexFormat)))

(defn- journal-file [dir] (io/file dir "meta" "_journal.json"))

(defn- read-journal [dir] (json/read (slurp (journal-file dir))))

(defn- sha256 [^String s]
  (.formatHex (HexFormat/of) (.digest (MessageDigest/getInstance "SHA-256") (.getBytes s StandardCharsets/UTF_8))))

(defn migrations
  "The migrations in order: {:tag :when :sql :hash :statements}."
  [dir]
  (for [{:keys [tag when]} (:entries (read-journal dir))]
    (let [sql (slurp (io/file dir (str tag ".sql")))]
      {:tag tag
       :when when
       :sql sql
       :hash (sha256 sql)
       :statements (remove str/blank? (str/split sql #"--> statement-breakpoint"))})))

(defn migrate!
  "Runs pending migrations in one transaction. Returns the tags that ran."
  [dir]
  (db/transaction
   (fn [tx]
     (db/query tx "create schema if not exists drizzle" [])
     (db/query tx "create table if not exists drizzle.__drizzle_migrations (id serial primary key, hash text not null, created_at bigint)" [])
     ;; One migrator at a time, e.g. when several copies of the app start together.
     (db/query tx "lock table drizzle.__drizzle_migrations in exclusive mode" [])
     (let [last-when (:created-at (db/query-one tx "select created_at from drizzle.__drizzle_migrations order by created_at desc limit 1" []))
           pending (filterv #(or (nil? last-when) (< last-when (:when %))) (migrations dir))]
       (doseq [{:keys [statements hash when]} pending]
         (doseq [st statements] (db/query tx st []))
         (db/query tx "insert into drizzle.__drizzle_migrations (hash, created_at) values (?, ?)" [hash when]))
       (mapv :tag pending)))))

(defn- pretty
  "JSON laid out as JavaScript's JSON.stringify(x, null, 2) does, so the journal's diffs stay small."
  ([x] (pretty x ""))
  ([x indent]
   (let [inner (str indent "  ")]
     (cond
       (map? x) (str "{\n" (str/join ",\n" (for [[k v] x] (str inner (json/write (json/camel k)) ": " (pretty v inner)))) "\n" indent "}")
       (sequential? x) (if (empty? x) "[]" (str "[\n" (str/join ",\n" (for [v x] (str inner (pretty v inner)))) "\n" indent "]"))
       :else (json/write x)))))

(defn new-migration!
  "Adds an empty migration file and its journal entry. Returns the file's path."
  [dir name]
  (let [journal (read-journal dir)
        entries (:entries journal)
        idx (count entries)
        slug (-> (str/lower-case name) (str/replace #"[^a-z0-9]+" "_") (str/replace #"^_|_$" ""))
        tag (format "%04d_%s" idx slug)
        file (io/file dir (str tag ".sql"))
        entry (array-map :idx idx :version "7" :when (System/currentTimeMillis) :tag tag :breakpoints true)]
    (spit file "-- Write the SQL here. Separate statements with a line: --> statement-breakpoint\n")
    (spit (journal-file dir) (str (pretty (assoc journal :entries (conj (vec entries) entry))) "\n"))
    (str file)))
