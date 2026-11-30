(ns emogram.server.auth
  "Emogram's own username and password accounts: Argon2 hashes, and database sessions in an
  httpOnly cookie. The cookie holds a random token; the database holds only its SHA-256."
  (:require [emogram.server.db :as db]
            [emogram.server.env :as env]
            [emogram.server.http :as http]
            [emogram.server.password :as password])
  (:import (java.nio.charset StandardCharsets)
           (java.security MessageDigest SecureRandom)
           (java.sql Timestamp)
           (java.time Duration Instant)
           (java.util Base64 HexFormat)))

(def cookie-name "emogram_session")
(def ^:private lifetime (Duration/ofDays 30))
(def min-password-length 10)

(defonce ^:private random (SecureRandom.))

;; ---------- Passwords ----------

(defn hash-password [pw] (password/hash-password pw))
(defn verify-password [password-hash pw] (password/verify password-hash pw))

(def ^:private words
  ["amber" "brook" "cedar" "delta" "ember" "fable" "grove" "harbor" "island" "jasper"
   "kettle" "lantern" "meadow" "nectar" "orchid" "pebble" "quartz" "river" "saffron" "timber"
   "umber" "violet" "willow" "yarrow" "zephyr" "basil" "cobalt" "drift" "falcon" "garnet"])

(defn temporary-password
  "A readable temporary password, e.g. meadow-cobalt-river-42. The person must change it on next sign-in."
  []
  (let [pick #(words (.nextInt ^SecureRandom random (count words)))]
    (str (pick) "-" (pick) "-" (pick) "-" (+ 10 (.nextInt ^SecureRandom random 90)))))

(defn normalise-username
  "Lower-case letters, digits, dots, dashes and underscores; 3 to 32 characters. Nil if not."
  [raw]
  (let [u (.toLowerCase (.trim (str raw)))]
    (when (re-matches #"[a-z0-9._-]{3,32}" u) u)))

;; ---------- Sessions ----------

(defn- hash-token [^String token]
  (.formatHex (HexFormat/of) (.digest (MessageDigest/getInstance "SHA-256") (.getBytes token StandardCharsets/UTF_8))))

(defn- new-token []
  (let [bs (byte-array 32)]
    (.nextBytes ^SecureRandom random bs)
    (.encodeToString (.withoutPadding (Base64/getUrlEncoder)) bs)))

(defn- from-now ^Instant [^Duration d] (.plus (Instant/now) d))

(defn start-session
  "Starts a session for the user. Returns the Set-Cookie header value."
  [user-id]
  (let [token (new-token)
        expires (from-now lifetime)]
    (db/query "insert into sessions (id, user_id, expires_at) values (?, ?, ?)"
              [(hash-token token) user-id (Timestamp/from expires)])
    (http/set-cookie cookie-name token {:expires expires :secure (env/cookie-secure?)})))

(defn clear-cookie [] (http/set-cookie cookie-name "" {:max-age 0 :secure (env/cookie-secure?)}))

(defn- session-token [req] (get (http/parse-cookies (http/header req "cookie")) cookie-name))

(defn read-session
  "The signed-in user's id, or nil. Extends the session when it's past half its life."
  [req]
  (when-let [token (session-token req)]
    (let [id (hash-token token)]
      (when-let [{:keys [user-id ^Timestamp expires-at]} (db/query-one "select user_id, expires_at from sessions where id = ?" [id])]
        (let [left (- (.getTime expires-at) (System/currentTimeMillis))]
          (cond
            (neg? left) (do (db/query "delete from sessions where id = ?" [id]) nil)
            (< left (/ (.toMillis lifetime) 2))
            (do (db/query "update sessions set expires_at = ? where id = ?" [(Timestamp/from (from-now lifetime)) id])
                user-id)
            :else user-id))))))

(defn end-session [req]
  (when-let [token (session-token req)]
    (db/query "delete from sessions where id = ?" [(hash-token token)])))

(defn end-all-sessions
  "Signs a user out everywhere, e.g. after a Researcher resets their password."
  [user-id]
  (db/query "delete from sessions where user_id = ?" [user-id]))

;; ---------- The signed-in user ----------

(defn current-user
  "The signed-in user {:id :username :display-name :role :must-change-password}, or nil."
  [req]
  (when-let [user-id (read-session req)]
    (db/query-one "select id, username, display_name, role, must_change_password from users where id = ?" [user-id])))

(defn home-for [{:keys [role]}] (if (= role "researcher") "/r" "/g"))

(defn require-user
  "The signed-in user. Otherwise stops with 401 or 403 and where to go: to sign in, to change
  a temporary password, or home if they have the wrong role."
  ([req] (require-user req nil {}))
  ([req role] (require-user req role {}))
  ([req role {:keys [allow-temporary-password]}]
   (let [u (current-user req)]
     (cond
       (nil? u) (http/fail! 401 "Please sign in." {:redirect "/sign-in"})
       (and (:must-change-password u) (not allow-temporary-password))
       (http/fail! 403 "Choose your own password first." {:redirect "/account/password"})
       (and role (not= role (:role u))) (http/fail! 403 "That's not for your account." {:redirect "/"})
       :else u))))
