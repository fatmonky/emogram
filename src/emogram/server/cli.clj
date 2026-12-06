(ns emogram.server.cli
  "Admin commands. Run them with `java -jar emogram.jar <command>`, or through npm in a checkout.

    migrate
        Applies any database migrations that haven't run yet. The Docker image runs this
        before the app starts.
    create-researcher <username> \"<Display name>\"
        Creates a Researcher with a temporary password, which they change when they first
        sign in. (Researchers can also sign up at /sign-up unless RESEARCHER_SIGNUP=off;
        Interviewees join by invite link.)
    delete-researcher <username>
        Deletes a Researcher's account and every Project they run, with its Grams and the
        accounts of Interviewees in no other Project. Researchers can also do this themselves
        from their Account page.
    delete-expired
        Deletes every expired Project now. The server also does this every 10 minutes.
    new-migration <name>
        Adds an empty migration to drizzle/.

  DATABASE_URL comes from the environment, or from .env.local.
  Each command returns the process exit code."
  (:require [clojure.string :as str]
            [emogram.server.auth :as auth]
            [emogram.server.db :as db]
            [emogram.server.env :as env]
            [emogram.server.migrate :as migrate]
            [emogram.server.retention :as retention]))

(defn- migrations-dir [] (env/get-env "MIGRATIONS_DIR" "drizzle"))

(defn- fail [& lines]
  (binding [*out* *err*] (doseq [l lines] (println l)))
  1)

(defn- run-migrate []
  (try
    (doseq [t (migrate/migrate! (migrations-dir))] (println "Applied" t))
    (println "Database is up to date.")
    0
    (catch Exception e (fail (str "Migration failed: " (ex-message e))))))

(defn- run-create-researcher [raw-username display-name]
  (let [username (auth/normalise-username raw-username)
        display-name (str/trim (str display-name))]
    (if (or (not username) (str/blank? display-name))
      (fail "Usage: npm run researcher:create -- <username> \"<Display name>\""
            "Usernames are 3–32 lower-case letters, digits, dots, dashes or underscores.")
      (let [temp (auth/temporary-password)]
        (try
          (db/query "insert into users (username, display_name, password_hash, role, must_change_password)
                     values (?, ?, ?, 'researcher', true)" [username display-name (auth/hash-password temp)])
          (println (str "Created Researcher \"" username "\". Temporary password: " temp))
          (println "They'll be asked to choose a new password when they first sign in.")
          0
          ;; Report the database's own message only, never the query (which holds the hash).
          (catch Exception e
            (let [msg (str (ex-message e))]
              (fail (cond
                      (str/includes? msg "unique") (str "The username \"" username "\" is already taken.")
                      (and (str/includes? msg "relation") (str/includes? msg "does not exist"))
                      (str msg ". Run the migrations first (npm run db:migrate).")
                      :else msg)))))))))

(defn- run-delete-researcher [raw-username]
  (let [username (auth/normalise-username raw-username)
        row (when username (db/query-one "select id from users where username = ? and role = 'researcher'" [username]))]
    (cond
      (not username) (fail "Usage: npm run researcher:delete -- <username>")
      (not row) (fail (str "There's no Researcher with the username \"" username "\"."))
      :else (let [{:keys [projects accounts]} (retention/delete-account! (:id row))]
              (println (str "Deleted Researcher \"" username "\", " projects " Project(s) and " accounts " Interviewee account(s)."))
              0))))

(defn run
  "Runs a command from the command line and returns the exit code."
  [args]
  (env/load-dotenv!)
  (let [[cmd & more] (remove #{"--"} args)]
    (try
      (case cmd
        "migrate" (run-migrate)
        "delete-expired" (let [{:keys [projects retrograms accounts]} (retention/delete-expired!)]
                           (println (str "Deleted " projects " expired Project(s), " retrograms " Retrogram(s) and "
                                         accounts " Interviewee account(s)."))
                           0)
        "delete-researcher" (run-delete-researcher (first more))
        "create-researcher" (apply run-create-researcher (take 2 (concat more [nil nil])))
        "new-migration" (if-let [n (first more)]
                          (do (println "Created" (migrate/new-migration! (migrations-dir) n)) 0)
                          (fail "Usage: npm run db:new-migration -- <name>"))
        (fail "Commands: migrate | create-researcher <username> \"<Display name>\" | delete-researcher <username> | delete-expired | new-migration <name>"))
      (finally (db/close!)))))
