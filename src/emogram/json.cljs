(ns emogram.json
  "JSON between the browser app and the server: camelCase on the wire, kebab-case keywords
  in Clojure."
  (:require [clojure.string :as str]))

(defn- camel [k] (str/replace (name k) #"-([a-z])" (fn [[_ c]] (str/upper-case c))))
(defn- kebab [s] (keyword (str/replace s #"[A-Z]" #(str "-" (str/lower-case %)))))

(defn ->js
  "Clojure data as JSON-ready JavaScript. Keyword keys become camelCase; string keys (such
  as Sticky ids) are kept as they are."
  [x]
  (cond
    (map? x) (let [o #js {}]
               (doseq [[k v] x] (aset o (if (keyword? k) (camel k) (str k)) (->js v)))
               o)
    (or (sequential? x) (set? x)) (into-array (map ->js x))
    (keyword? x) (name x)
    :else x))

(defn <-js
  "Parsed JSON as Clojure data, with camelCase keys as kebab-case keywords."
  [x]
  (cond
    (array? x) (mapv <-js x)
    (and (some? x) (= (type x) js/Object)) (into {} (for [k (js-keys x)] [(kebab k) (<-js (aget x k))]))
    :else x))

(defn write "Clojure data as a JSON string." [x] (js/JSON.stringify (->js x)))
