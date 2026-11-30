(ns emogram.server.http
  "Small HTTP helpers on top of Ring: JSON in and out, cookies, and errors that carry a status.
  A handler takes a Ring request (plus :params from the route and the parsed JSON :body) and
  returns a response map {:status :headers :body}; a map or vector :body is sent as JSON."
  (:require [clojure.string :as str]
            [emogram.server.json :as json])
  (:import (java.io InputStream)
           (java.net URLDecoder URLEncoder)
           (java.nio.charset StandardCharsets)
           (java.time Instant ZoneOffset)
           (java.time.format DateTimeFormatter)))

;; ---------- Responses and errors ----------

(defn json [status body] {:status status :body body})
(defn ok [body] (json 200 body))

(defn fail!
  "Stops the handler with an error response, e.g. (fail! 404 \"Not found\")."
  ([status message] (fail! status message {}))
  ([status message extra] (throw (ex-info message (merge {:status status :error message} extra)))))

(defn not-found! [] (fail! 404 "That page doesn't exist, or isn't yours to see."))

;; ---------- Requests ----------

(def max-body-bytes (* 2 1024 1024))

(defn read-body
  "The request body as a string. Stops with 413 past max-body-bytes."
  [{:keys [body]}]
  (if-not body
    ""
    (let [bs (.readNBytes ^InputStream body (inc max-body-bytes))]
      (when (> (alength bs) max-body-bytes)
        (fail! 413 "That's too much to save at once."))
      (String. bs StandardCharsets/UTF_8))))

(defn parse-json-body [s]
  (if (str/blank? s)
    {}
    (try (json/read s)
         (catch Exception _ (fail! 400 "That request couldn't be read.")))))

(defn decode-component
  "Like JavaScript's decodeURIComponent: %-escapes only, a + stays a +."
  [s]
  (URLDecoder/decode (str/replace s "+" "%2B") StandardCharsets/UTF_8))

(defn- encode-component [s]
  (-> (URLEncoder/encode (str s) StandardCharsets/UTF_8) (str/replace "+" "%20")))

(defn parse-cookies [header]
  (into {} (for [part (str/split (or header "") #";\s*")
                 :let [[k v] (str/split part #"=" 2)]
                 :when (and (seq k) v)]
             [k (try (decode-component v) (catch Exception _ v))])))

(defn header [req k] (get-in req [:headers k]))

(defn origin
  "The address people use to reach the app, for invite links: APP_URL, or taken from the request."
  [req app-url]
  (if app-url
    (str/replace app-url #"/$" "")
    (str (or (header req "x-forwarded-proto") "http") "://" (or (header req "x-forwarded-host") (header req "host")))))

(defn set-cookie
  "A Set-Cookie header value."
  [name value {:keys [^Instant expires secure max-age]}]
  (str name "=" (encode-component value) "; Path=/; HttpOnly; SameSite=Lax"
       (when expires (str "; Expires=" (.format DateTimeFormatter/RFC_1123_DATE_TIME (.atZone expires ZoneOffset/UTC))))
       (when max-age (str "; Max-Age=" max-age))
       (when secure "; Secure")))
