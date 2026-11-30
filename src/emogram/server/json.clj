(ns emogram.server.json
  "JSON between the browser app and the server: camelCase on the wire, kebab-case keywords in
  Clojure. String keys (such as Sticky ids) are written as they are. Matches emogram.json,
  the browser app's side."
  (:refer-clojure :exclude [read])
  (:require [clojure.string :as str]
            [jsonista.core :as j])
  (:import (com.fasterxml.jackson.core JsonGenerator)
           (java.sql Timestamp)
           (java.time Instant)
           (java.time.temporal ChronoUnit)))

(defn camel [k] (str/replace (name k) #"-([a-z])" (fn [[_ c]] (str/upper-case c))))
(defn kebab [s] (keyword (str/replace s #"[A-Z]" #(str "-" (str/lower-case %)))))

(defn iso
  "An instant as JavaScript writes dates in JSON, to the millisecond, e.g. 2026-11-30T01:02:03.456Z."
  [^Instant t]
  (str (.truncatedTo t ChronoUnit/MILLIS)))

(def ^:private mapper
  (j/object-mapper
   {:encode-key-fn #(if (keyword? %) (camel %) (str %))
    :decode-key-fn kebab
    :encoders {Instant (fn [t ^JsonGenerator g] (.writeString g ^String (iso t)))
               Timestamp (fn [^Timestamp t ^JsonGenerator g] (.writeString g ^String (iso (.toInstant t))))}}))

(defn write "Clojure data as a JSON string." [x] (j/write-value-as-string x mapper))

(defn read
  "A JSON string as Clojure data, with camelCase keys as kebab-case keywords. With
  `:string-keys`, keys are left as strings (for maps keyed by Sticky id)."
  ([s] (j/read-value s mapper))
  ([s _string-keys] (j/read-value s j/default-object-mapper)))
