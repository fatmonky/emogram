(ns emogram.server.retention
  "Deletes expired Projects: the Project, its invite link, every Gram and membership in it,
  and the accounts of Interviewees who were in no other Project. Runs every few minutes while
  the server is up, and as `java -jar emogram.jar delete-expired`. Expired Projects are
  already hidden from every page before this runs (see emogram.server.api)."
  (:require [emogram.gram.retention :as retention]
            [emogram.server.db :as db])
  (:import (java.util.concurrent Executors ScheduledExecutorService ThreadFactory TimeUnit)))

(def expiry-sql
  "SQL for a Project's expiry time, `retention/days` from now."
  (str "now() + interval '" retention/days " days'"))

(defn delete-expired!
  "Deletes every expired Project and what belongs only to it. Returns {:projects :accounts},
  the number of each deleted."
  []
  (db/transaction
   (fn [tx]
     (let [expired (mapv :id (db/query tx "select id from projects where expires_at <= now() for update" []))]
       (if (empty? expired)
         {:projects 0 :accounts 0}
         (let [in (str "(" (apply str (interpose "," (repeat (count expired) "?"))) ")")
               people (mapv :user-id (db/query tx (str "select distinct user_id from participants where project_id in " in) expired))]
           ;; Grams and memberships go with the Project (on delete cascade).
           (db/query tx (str "delete from projects where id in " in) expired)
           (let [accounts (if (empty? people)
                            []
                            (db/query tx (str "delete from users u where u.role = 'interviewee' and u.id in ("
                                              (apply str (interpose "," (repeat (count people) "?")))
                                              ") and not exists (select 1 from participants p where p.user_id = u.id) returning u.id")
                                      people))]
             {:projects (count expired) :accounts (count accounts)})))))))

(defonce ^:private scheduler (atom nil))

(defn- sweep! []
  (try
    (let [{:keys [projects accounts]} (delete-expired!)]
      (when (pos? projects)
        (println (str "Deleted " projects " expired Project" (when (not= 1 projects) "s")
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
