(ns emogram.server.retention
  "Deletes expired Projects: the Project, its invite link, every Gram and membership in it,
  and the accounts of Interviewees who were in no other Project and have no Retrogram.
  Deletes expired Retrograms the same way. Runs every few minutes while
  the server is up, and as `java -jar emogram.jar delete-expired`. Expired Projects are
  already hidden from every page before this runs (see emogram.server.api).

  Also deletes an account when its owner asks: an Interviewee's with their Grams, or a
  Researcher's with all their Projects, deleted the same way as expired ones."
  (:require [emogram.gram.retention :as retention]
            [emogram.server.db :as db])
  (:import (java.util.concurrent Executors ScheduledExecutorService ThreadFactory TimeUnit)))

(def expiry-sql
  "SQL for a Project's expiry time, `retention/days` from now."
  (str "now() + interval '" retention/days " days'"))

(defn- placeholders [xs] (str "(" (apply str (interpose "," (repeat (count xs) "?"))) ")"))

(defn- delete-lone-interviewees!
  "Deletes the accounts of these Interviewees who are no longer in any Project and have no
  Retrogram. Returns how many."
  [tx user-ids]
  (if (empty? user-ids)
    0
    (count (db/query tx (str "delete from users u where u.role = 'interviewee' and u.id in " (placeholders user-ids)
                             " and not exists (select 1 from participants p where p.user_id = u.id)"
                             " and not exists (select 1 from retrograms r where r.user_id = u.id) returning u.id")
                     user-ids))))

(defn- delete-expired-projects!
  "Deletes expired Projects. Returns [how many, the Interviewees who were in them]."
  [tx]
  (let [expired (mapv :id (db/query tx "select id from projects where expires_at <= now() for update" []))]
    (if (empty? expired)
      [0 []]
      (let [in (placeholders expired)
            people (mapv :user-id (db/query tx (str "select distinct user_id from participants where project_id in " in) expired))]
        ;; Grams and memberships go with the Project (on delete cascade).
        (db/query tx (str "delete from projects where id in " in) expired)
        [(count expired) people]))))

(defn- delete-expired-retrograms!
  "Deletes expired Retrograms. Returns [how many, their owners]."
  [tx]
  (let [rows (db/query tx "delete from retrograms where expires_at <= now() returning user_id" [])]
    [(count rows) (distinct (map :user-id rows))]))

(defn delete-expired!
  "Deletes every expired Project and Retrogram, and what belongs only to them. Returns
  {:projects :retrograms :accounts}, the number of each deleted."
  []
  (db/transaction
   (fn [tx]
     (let [[projects people] (delete-expired-projects! tx)
           [retrograms owners] (delete-expired-retrograms! tx)]
       {:projects projects :retrograms retrograms
        :accounts (delete-lone-interviewees! tx (vec (distinct (concat people owners))))}))))

(defn delete-account!
  "Deletes an account, with its Retrograms. An Interviewee's Grams and memberships go with
  it. A Researcher's Projects go too, with the accounts of their Interviewees who were in no other Project.
  Returns {:projects :accounts} (the Projects and other accounts deleted), or nil if there's
  no such account."
  [user-id]
  (db/transaction
   (fn [tx]
     (when (db/query-one tx "select id from users where id = ? for update" [user-id])
       (let [projects (db/query tx "select id from projects where researcher_id = ?" [user-id])
             people (mapv :user-id (db/query tx "select distinct pa.user_id from participants pa
                                                 join projects p on p.id = pa.project_id where p.researcher_id = ?" [user-id]))]
         ;; Their Grams, memberships, sessions and Projects (with everything in them) go too (on delete cascade).
         (db/query tx "delete from users where id = ?" [user-id])
         {:projects (count projects) :accounts (delete-lone-interviewees! tx people)})))))

(defn delete-project!
  "Deletes one Project now, as if it had expired: its invite link, every Gram and membership,
  and the accounts of its Interviewees who are in no other Project and have no Retrogram.
  Returns {:accounts}, how many accounts went with it."
  [project-id]
  (db/transaction
   (fn [tx]
     (let [people (mapv :user-id (db/query tx "select user_id from participants where project_id = ?" [project-id]))]
       ;; Grams and memberships go with the Project (on delete cascade).
       (db/query tx "delete from projects where id = ?" [project-id])
       {:accounts (delete-lone-interviewees! tx people)}))))

(defn remove-participant!
  "Takes an Interviewee out of a Project, for someone who joined in error: deletes their Gram
  and membership, and their account if they're in no other Project and have no Retrogram.
  Returns {:accounts}, 1 if their account went too."
  [project-id user-id]
  (db/transaction
   (fn [tx]
     (db/query tx "delete from grams where project_id = ? and user_id = ?" [project-id user-id])
     (db/query tx "delete from participants where project_id = ? and user_id = ?" [project-id user-id])
     {:accounts (delete-lone-interviewees! tx [user-id])})))

(defonce ^:private scheduler (atom nil))

(defn- sweep! []
  (try
    (let [{:keys [projects retrograms accounts]} (delete-expired!)]
      (when (pos? (+ projects retrograms))
        (println (str "Deleted " projects " expired Project" (when (not= 1 projects) "s")
                      ", " retrograms " Retrogram" (when (not= 1 retrograms) "s")
                      " and " accounts " Interviewee account" (when (not= 1 accounts) "s") "."))))
    (catch Exception e
      (binding [*out* *err*] (println "Deleting expired Projects failed:" (ex-message e))))))

(defn start!
  "Deletes expired Projects a minute after the server starts (after any migration has run),
  then every `minutes` (default 10)."
  ([] (start! 10))
  ([minutes]
   (when-let [^ScheduledExecutorService s @scheduler] (.shutdownNow s))
   (let [s (Executors/newSingleThreadScheduledExecutor
            (reify ThreadFactory
              (newThread [_ r] (doto (Thread. ^Runnable r "emogram-retention") (.setDaemon true)))))]
     (.scheduleWithFixedDelay s ^Runnable sweep! 1 (long minutes) TimeUnit/MINUTES)
     (reset! scheduler s))))

(defn stop! []
  (when-let [^ScheduledExecutorService s @scheduler]
    (.shutdownNow s)
    (reset! scheduler nil)))
