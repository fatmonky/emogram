(ns emogram.server.password
  "Argon2id password hashes in the standard PHC string form,
  e.g. $argon2id$v=19$m=19456,t=2,p=1$<salt>$<hash>.
  The settings match the first version of Emogram (@node-rs/argon2's defaults), and `verify`
  reads any Argon2 PHC string, so every existing hash keeps working."
  (:require [clojure.string :as str])
  (:import (java.nio.charset StandardCharsets)
           (java.security MessageDigest SecureRandom)
           (java.util Base64)
           (org.bouncycastle.crypto.generators Argon2BytesGenerator)
           (org.bouncycastle.crypto.params Argon2Parameters Argon2Parameters$Builder)))

(def ^:private settings {:m 19456 :t 2 :p 1 :salt-bytes 16 :hash-bytes 32})

(def ^:private types
  {"argon2id" Argon2Parameters/ARGON2_id "argon2i" Argon2Parameters/ARGON2_i "argon2d" Argon2Parameters/ARGON2_d})

(defonce ^:private random (SecureRandom.))

(defn- b64 [^bytes bs] (.encodeToString (.withoutPadding (Base64/getEncoder)) bs))
;; PHC strings leave out the = padding; Java's decoder accepts that.
(defn- unb64 ^bytes [^String s] (.decode (Base64/getDecoder) s))

(defn- argon2 ^bytes [{:keys [type version m t p ^bytes salt n]} ^String password]
  (let [params (-> (Argon2Parameters$Builder. (int type))
                   (.withVersion (int version))
                   (.withMemoryAsKB (int m))
                   (.withIterations (int t))
                   (.withParallelism (int p))
                   (.withSalt salt)
                   (.build))
        out (byte-array n)]
    (doto (Argon2BytesGenerator.)
      (.init params)
      (.generateBytes (.getBytes password StandardCharsets/UTF_8) out))
    out))

(defn hash-password [password]
  (let [{:keys [m t p salt-bytes hash-bytes]} settings
        salt (byte-array salt-bytes)
        _ (.nextBytes ^SecureRandom random salt)
        h (argon2 {:type Argon2Parameters/ARGON2_id :version 19 :m m :t t :p p :salt salt :n hash-bytes} password)]
    (str "$argon2id$v=19$m=" m ",t=" t ",p=" p "$" (b64 salt) "$" (b64 h))))

(defn- parse [phc]
  (when-let [[_ type v m t p salt h] (re-matches #"\$(argon2(?:id|i|d))\$(?:v=(\d+)\$)?m=(\d+),t=(\d+),p=(\d+)\$([^$]+)\$([^$]+)" (str phc))]
    (let [h (unb64 h)]
      {:type (types type) :version (if v (parse-long v) 16)
       :m (parse-long m) :t (parse-long t) :p (parse-long p)
       :salt (unb64 salt) :hash h :n (alength h)})))

(defn verify
  "True if the password matches the PHC hash string. False for a wrong password or an
  unreadable hash."
  [phc password]
  (boolean
   (try
     (when-let [{:keys [hash] :as params} (and (not (str/blank? phc)) (parse phc))]
       (MessageDigest/isEqual ^bytes hash (argon2 params (str password))))
     (catch Exception _ false))))
