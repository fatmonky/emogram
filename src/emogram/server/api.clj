(ns emogram.server.api
  "The JSON API the browser app talks to. Every handler checks who is signed in before it
  reads or changes anything: Researchers see only their own Projects and only completed
  Grams; Interviewees see only their own Gram; a Retrogram is seen only by its owner. A
  Project or Retrogram past its expires_at is treated as gone everywhere, before
  emogram.server.retention deletes it."
  (:require [clojure.string :as str]
            [emogram.gram.doc :as doc]
            [emogram.gram.palette :as palette]
            [emogram.gram.retrogram :as retrogram]
            [emogram.gram.sticky-colors :as colors]
            [emogram.server.auth :as auth]
            [emogram.server.db :as db]
            [emogram.server.env :as env]
            [emogram.server.http :as http :refer [not-found! ok]]
            [emogram.server.json :as json]
            [emogram.server.retention :as retention])
  (:import (java.security SecureRandom)
           (java.util Base64)))

(def ^:private wrong-credentials "That username and password don't match. Check them and try again.")
(def ^:private consent-missing "Please tick the box to confirm you agree before joining.")
(def ^:private invite-gone "This invite link no longer works. Ask your Researcher for a new one.")

(defn- s [x] (if (string? x) x ""))

(defn- user-json [u]
  (when u (select-keys u [:id :username :display-name :role :must-change-password])))

(defn- with-cookie [response cookie] (assoc-in response [:headers "Set-Cookie"] cookie))

(defn- check-new-password [password confirm]
  (cond
    (< (count password) auth/min-password-length)
    (str "Choose a password of at least " auth/min-password-length " characters.")
    (not= password confirm) "The two passwords don't match."))

(defn- check-credentials [{:keys [username password]}]
  (when-let [u (auth/normalise-username (s username))]
    (when-let [row (db/query-one "select * from users where username = ?" [u])]
      (when (auth/verify-password (:password-hash row) (s password))
        row))))

(defn- uuid! [id] (when-not (db/uuid-string? id) (not-found!)) id)

;; ---------- Account ----------

(defn me
  "Who is signed in. A Researcher account with no Projects is shown as an Individual's."
  [req]
  (ok {:user (when-let [u (auth/current-user req)]
               (cond-> (user-json u)
                 (= "researcher" (:role u))
                 (assoc :has-projects (some? (db/query-one "select 1 as one from projects where researcher_id = ? and expires_at > now() limit 1"
                                                           [(:id u)])))))
       :researcher-signup (env/researcher-signup?)}))

(defn- new-account
  "The cleaned-up name and username for a new account, or {:error ...} saying what's wrong."
  [{:keys [display-name username password confirm]}]
  (let [name (str/trim (s display-name))
        uname (auth/normalise-username (s username))]
    (if-let [problem (cond
                       (or (str/blank? name) (> (count name) 80)) "Enter your name (up to 80 characters)."
                       (not uname) "Usernames are 3 to 32 characters: letters, numbers, dots, dashes or underscores."
                       :else (check-new-password (s password) (s confirm)))]
      {:error problem}
      {:name name :username uname})))

(defn- username-taken [uname where]
  (str "The username \"" uname "\" is taken. Try another, or sign in " where "if it's yours."))

(defn sign-up
  "Creates a Researcher account and signs them in, when Researcher sign-up is on."
  [{:keys [body] :as req}]
  (let [values {:display-name (s (:display-name body)) :username (s (:username body))}
        {:keys [error name username]} (new-account body)]
    (cond
      (not (env/researcher-signup?))
      (http/json 403 {:error "Researcher sign-up is closed here. Ask whoever runs this Emogram for an account."})
      error (http/json 400 {:error error :values values})
      :else
      (if-let [row (db/query-one "insert into users (username, display_name, password_hash, role) values (?, ?, ?, 'researcher')
                                  on conflict do nothing returning id" [username name (auth/hash-password (:password body))])]
        (do (auth/end-session req)
            (with-cookie (ok {:redirect "/r"}) (auth/start-session (:id row))))
        (http/json 400 {:error (username-taken username "") :values values})))))

(defn sign-in [{:keys [body] :as req}]
  (auth/end-session req)
  (if-let [u (check-credentials body)]
    (with-cookie (ok {:redirect (if (:must-change-password u) "/account/password" (auth/home-for u))})
      (auth/start-session (:id u)))
    (http/json 400 {:error wrong-credentials})))

(defn sign-out [req]
  (auth/end-session req)
  (with-cookie (ok {:redirect "/sign-in"}) (auth/clear-cookie)))

(defn change-password [{:keys [body] :as req}]
  (let [user (auth/require-user req nil {:allow-temporary-password true})
        row (db/query-one "select password_hash from users where id = ?" [(:id user)])
        {:keys [current password confirm]} body]
    (if-not (auth/verify-password (:password-hash row) (s current))
      (http/json 400 {:error "Your current password isn't right."})
      (if-let [problem (or (check-new-password (s password) (s confirm))
                           (when (= password current) "Choose a password that's different from your current one."))]
        (http/json 400 {:error problem})
        (do (db/query "update users set password_hash = ?, must_change_password = false where id = ?"
                      [(auth/hash-password password) (:id user)])
            (auth/end-all-sessions (:id user))
            (with-cookie (ok {:redirect (auth/home-for user)}) (auth/start-session (:id user))))))))

(defn delete-account
  "Deletes the signed-in person's account, once they've given their password: an Interviewee's
  Grams, or a Researcher's Projects. Exports already made aren't affected."
  [{:keys [body] :as req}]
  (let [user (auth/require-user req)
        row (db/query-one "select password_hash from users where id = ?" [(:id user)])]
    (if-not (auth/verify-password (:password-hash row) (s (:password body)))
      (http/json 400 {:error "That password isn't right."})
      (do (retention/delete-account! (:id user))
          (with-cookie (ok {:redirect "/?deleted=1"}) (auth/clear-cookie))))))

;; ---------- Invite ----------

(defn- invite-by-token [token]
  (db/query-one "select p.id, p.name, p.expires_at, u.display_name as researcher_name
                 from projects p join users u on u.id = p.researcher_id
                 where p.invite_token = ? and p.expires_at > now()" [token]))

(defn- join-project!
  "Adds the Interviewee to the Project (idempotent) and gives them an empty Gram."
  [project-id user-id]
  (db/transaction
   (fn [tx]
     ;; One join at a time per Project, so colours are handed out in order.
     (db/query tx "select id from projects where id = ? for update" [project-id])
     (when (empty? (db/query tx "select id from participants where project_id = ? and user_id = ?" [project-id user-id]))
       (let [taken (map :color-index (db/query tx "select color_index from participants where project_id = ?" [project-id]))]
         (db/query tx "insert into participants (project_id, user_id, color_index, consented_at) values (?, ?, ?, now())"
                   [project-id user-id (palette/free-index taken)])
         (db/query tx "insert into grams (project_id, user_id) values (?, ?) on conflict do nothing" [project-id user-id]))))))

(defn invite [{:keys [params]}]
  (let [inv (invite-by-token (:token params))]
    (ok {:invite (when inv {:project-name (:name inv) :researcher-name (:researcher-name inv) :expires-at (:expires-at inv)})})))

(defn join-new [{:keys [params body]}]
  (let [values {:display-name (s (:display-name body)) :username (s (:username body))}
        {:keys [error name username]} (new-account body)
        inv (invite-by-token (:token params))
        problem (cond
                  (not inv) invite-gone
                  (not (true? (:consent body))) consent-missing
                  :else error)]
    (if problem
      (http/json 400 {:error problem :values values})
      (if-let [row (db/query-one "insert into users (username, display_name, password_hash, role) values (?, ?, ?, 'interviewee')
                                  on conflict do nothing returning id" [username name (auth/hash-password (:password body))])]
        (do (join-project! (:id inv) (:id row))
            (with-cookie (ok {:redirect (str "/g/" (:id inv))}) (auth/start-session (:id row))))
        (http/json 400 {:error (username-taken username "below ") :values values})))))

(defn join-existing [{:keys [params body]}]
  (let [values {:username (s (:username body))}
        inv (invite-by-token (:token params))]
    (cond
      (not inv) (http/json 400 {:error invite-gone :values values})
      (not (true? (:consent body))) (http/json 400 {:error consent-missing :values values})
      :else
      (let [u (check-credentials body)]
        (cond
          (not u) (http/json 400 {:error wrong-credentials :values values})
          (not= "interviewee" (:role u)) (http/json 400 {:error "Researcher accounts can't join a Project as an Interviewee." :values values})
          :else (do (join-project! (:id inv) (:id u))
                    (with-cookie (ok {:redirect (if (:must-change-password u) "/account/password" (str "/g/" (:id inv)))})
                      (auth/start-session (:id u)))))))))

(defn join-signed-in [{:keys [params body] :as req}]
  (let [u (auth/current-user req)
        inv (invite-by-token (:token params))]
    (cond
      (or (not u) (not= "interviewee" (:role u))) (http/json 400 {:error "Sign in as an Interviewee to join."})
      (not inv) (http/json 400 {:error invite-gone})
      (not (true? (:consent body))) (http/json 400 {:error consent-missing})
      :else (do (join-project! (:id inv) (:id u))
                (ok {:redirect (str "/g/" (:id inv))})))))

;; ---------- Researcher ----------

(defonce ^:private random (SecureRandom.))

(defn- new-invite-token []
  (let [bs (byte-array 18)]
    (.nextBytes ^SecureRandom random bs)
    (.encodeToString (.withoutPadding (Base64/getUrlEncoder)) bs)))

(defn- owned-project
  "The Project, if it belongs to this Researcher; otherwise a 404."
  [project-id researcher-id]
  (uuid! project-id)
  (or (db/query-one "select * from projects where id = ? and researcher_id = ? and expires_at > now()" [project-id researcher-id])
      (not-found!)))

(defn- researcher-and-project [{:keys [params] :as req}]
  (let [user (auth/require-user req "researcher")]
    [user (owned-project (:id params) (:id user))]))

(defn- project-fields [{:keys [name primer]}]
  (let [name (str/trim (s name)) primer (str/trim (s primer))]
    (cond
      (or (str/blank? name) (> (count name) 120)) {:error "Give the Project a name (up to 120 characters)."}
      (or (str/blank? primer) (> (count primer) 1200)) {:error "Write a Primer (up to 1,200 characters)."}
      :else {:name name :primer primer})))

(defn list-projects [req]
  (let [user (auth/require-user req "researcher")]
    (ok {:projects (db/query "select id, name, created_at, expires_at from projects
                              where researcher_id = ? and expires_at > now() order by created_at desc" [(:id user)])})))

(defn create-project [{:keys [body] :as req}]
  (let [user (auth/require-user req "researcher")
        {:keys [error name primer]} (project-fields body)]
    (cond
      error (http/json 400 {:error error})
      (not (true? (:consent body))) (http/json 400 {:error "Tick the box to confirm consent before creating the Project."})
      :else (let [row (db/query-one (str "insert into projects (researcher_id, name, primer, invite_token, consent_confirmed_at, expires_at)
                                          values (?, ?, ?, ?, now(), " retention/expiry-sql ") returning id")
                                     [(:id user) name primer (new-invite-token)])]
              (ok {:redirect (str "/r/p/" (:id row))})))))

(defn- invite-url [req token] (str (http/origin req (env/get-env "APP_URL")) "/invite/" token))

(defn get-project [req]
  (let [[_ proj] (researcher-and-project req)
        people (db/query "select pa.id as participant_id, u.id as user_id, u.username, u.display_name, pa.color_index,
                                 g.id as gram_id, g.status, coalesce(jsonb_array_length(g.stickies), 0) as sticky_count,
                                 g.updated_at, g.done_at
                          from participants pa
                          join users u on u.id = pa.user_id
                          left join grams g on g.project_id = pa.project_id and g.user_id = pa.user_id
                          where pa.project_id = ? order by pa.joined_at asc" [(:id proj)])]
    (ok {:project {:id (:id proj) :name (:name proj) :primer (:primer proj) :invite-url (invite-url req (:invite-token proj))
                   :expires-at (:expires-at proj)}
         ;; A Gram's id is only shown once it's done.
         :people (mapv #(cond-> % (not= "done" (:status %)) (dissoc :gram-id)) people)})))

(defn update-project [{:keys [body] :as req}]
  (let [[_ proj] (researcher-and-project req)
        {:keys [error name primer]} (project-fields body)]
    (if error
      (http/json 400 {:error error})
      (do (db/query "update projects set name = ?, primer = ? where id = ?" [name primer (:id proj)])
          (ok {:saved true})))))

(defn replace-invite
  "Replaces the invite link; the old one stops working."
  [req]
  (let [[_ proj] (researcher-and-project req)
        token (new-invite-token)]
    (db/query "update projects set invite_token = ? where id = ?" [token (:id proj)])
    (ok {:invite-url (invite-url req token)})))

(defn renew
  "Restarts the Project's countdown: everything in it is now deleted 30 days from now."
  [req]
  (let [[_ proj] (researcher-and-project req)]
    (ok (db/query-one (str "update projects set expires_at = " retention/expiry-sql " where id = ? returning expires_at")
                      [(:id proj)]))))

(defn delete-project
  "Deletes the Project now, before its countdown runs out, with everything in it."
  [req]
  (let [[_ proj] (researcher-and-project req)]
    (retention/delete-project! (:id proj))
    (ok {:redirect "/r?project-deleted=1"})))

(defn- participant-user-id [{:keys [params]} proj]
  (let [user-id (:user-id params)]
    (when (db/uuid-string? user-id)
      (:user-id (db/query-one "select user_id from participants where project_id = ? and user_id = ?" [(:id proj) user-id])))))

(defn reset-password
  "Gives an Interviewee in this Project a temporary password, shown once to the Researcher."
  [req]
  (let [[_ proj] (researcher-and-project req)]
    (if-let [user-id (participant-user-id req proj)]
      (let [temporary (auth/temporary-password)]
        (db/query "update users set password_hash = ?, must_change_password = true where id = ?"
                  [(auth/hash-password temporary) user-id])
        (auth/end-all-sessions user-id)
        (ok {:temporary temporary}))
      (http/json 400 {:error "That person isn't in this Project."}))))

(defn- delete-gram-and-leave! [project-id user-id]
  (db/transaction
   (fn [tx]
     (db/query tx "delete from grams where project_id = ? and user_id = ?" [project-id user-id])
     (db/query tx "delete from participants where project_id = ? and user_id = ?" [project-id user-id]))))

(defn delete-participant
  "Removes an Interviewee from the Project, with their Gram, and their account if it's in no
  other Project and has no Retrogram. Exports already made aren't affected."
  [req]
  (let [[_ proj] (researcher-and-project req)]
    (ok (if-let [user-id (participant-user-id req proj)]
          (retention/remove-participant! (:id proj) user-id)
          {:accounts 0}))))

(defn reopen-gram
  "Sends a finished Gram back to its Interviewee to change. The Researcher can't see it
  again until they press \"I'm done\"."
  [req]
  (let [[_ proj] (researcher-and-project req)
        user-id (participant-user-id req proj)]
    (if (and user-id (db/query-one "update grams set status = 'draft', done_at = null
                                    where project_id = ? and user_id = ? and status = 'done' returning id"
                                   [(:id proj) user-id]))
      (ok {:status "draft"})
      (http/json 400 {:error "That Gram isn't marked done."}))))

(defn done-grams
  "Completed Grams only: the Researcher never sees a Gram that isn't done."
  [req]
  (let [[_ proj] (researcher-and-project req)
        rows (db/query "select g.id as gram_id, u.id as user_id, u.display_name, pa.color_index, g.start_label, g.stickies,
                               g.curve_on, g.pins_only, g.sticky_colors, g.done_at
                        from grams g
                        join users u on u.id = g.user_id
                        join participants pa on pa.project_id = g.project_id and pa.user_id = g.user_id
                        where g.project_id = ? and g.status = 'done' order by pa.joined_at asc" [(:id proj)])]
    (ok {:project (select-keys proj [:id :name :primer])
         :grams (mapv (fn [r] (-> r
                                  (update :stickies db/stickies)
                                  ;; As pairs, so Sticky ids are never mistaken for field names.
                                  (update :sticky-colors #(vec (db/sticky-colors %)))))
                      rows)})))

(defn set-person-color
  "Chooses an Interviewee's colour in this Project, from the Overlay's palette."
  [{:keys [body] :as req}]
  (let [[_ proj] (researcher-and-project req)
        index (:color-index body)]
    (cond
      (not (and (int? index) (< -1 index (count palette/interviewee-colors))))
      (http/json 400 {:error "That colour can't be used."})

      (db/query-one "update participants set color_index = ? where project_id = ? and user_id = ? returning user_id"
                    [index (:id proj) (participant-user-id req proj)])
      (ok {:ok true})

      :else (http/json 404 {:error "That person isn't in this Project."}))))

(defn set-sticky-color
  "Colours one Sticky on a Gram, as the Researcher reads it. Yellow clears the colour.
  Only the colour map changes; the Interviewee's Stickies are never written here."
  [{:keys [params body] :as req}]
  (let [[_ proj] (researcher-and-project req)
        {:keys [gram-id sticky-id]} params
        color (:color body)
        yellow? (= color colors/default-color)]
    (if-not (and (colors/color? color) (re-matches #"[\w-]{1,40}" (s sticky-id)) (db/uuid-string? gram-id))
      (http/json 400 {:error "That colour can't be used."})
      (if (db/query-one (str "update grams set sticky_colors = "
                             (if yellow?
                               "sticky_colors - ?::text"
                               "sticky_colors || jsonb_build_object(?::text, ?::text)")
                             " where id = ? and project_id = ? and status = 'done' returning id")
                        (-> [sticky-id] (cond-> (not yellow?) (conj color)) (conj gram-id (:id proj))))
        (ok {:ok true})
        (http/json 409 {:error "That Gram isn't available. It may have been reopened by its Interviewee."})))))

;; ---------- Interviewee ----------

(defn my-projects [req]
  (let [user (auth/require-user req "interviewee")]
    (ok {:projects (db/query "select p.id as project_id, p.name, p.expires_at, g.status, g.updated_at
                              from participants pa
                              join projects p on p.id = pa.project_id
                              left join grams g on g.project_id = pa.project_id and g.user_id = pa.user_id
                              where pa.user_id = ? and p.expires_at > now() order by pa.joined_at desc" [(:id user)])})))

(defn- my-membership
  "The Interviewee's own place in a Project they joined; otherwise a 404."
  [project-id user-id]
  (uuid! project-id)
  (or (db/query-one "select p.id, p.name, p.primer, p.expires_at, pa.walkthrough_seen_at, u.display_name as researcher_name
                     from participants pa
                     join projects p on p.id = pa.project_id
                     join users u on u.id = p.researcher_id
                     where pa.project_id = ? and pa.user_id = ? and p.expires_at > now()" [project-id user-id])
      (not-found!)))

(defn- interviewee-and-project [{:keys [params] :as req}]
  (let [user (auth/require-user req "interviewee")]
    [user (my-membership (:id params) (:id user))]))

(defn my-gram [req]
  (let [[user m] (interviewee-and-project req)
        _ (db/query "insert into grams (project_id, user_id) values (?, ?) on conflict do nothing" [(:id m) (:id user)])
        g (db/query-one "select start_label, stickies, curve_on, pins_only, status from grams where project_id = ? and user_id = ?"
                        [(:id m) (:id user)])]
    (ok {:project {:id (:id m) :name (:name m) :primer (:primer m) :expires-at (:expires-at m)}
         :researcher-name (:researcher-name m)
         :show-walkthrough (nil? (:walkthrough-seen-at m))
         :gram (update g :stickies db/stickies)})))

(defn autosave
  "Replaces the signed-in Interviewee's own Gram in this Project, while it's a draft."
  [{:keys [params body] :as req}]
  (let [u (auth/current-user req)]
    (if (or (not u) (not= "interviewee" (:role u)) (:must-change-password u))
      (http/json 401 {:error "Sign in again to keep saving."})
      (if-let [d (doc/parse-doc body)]
        (if (and (db/uuid-string? (:project-id params))
                 (db/query-one "update grams set start_label = ?, stickies = ?::jsonb, curve_on = ?, pins_only = ?, updated_at = now()
                                where project_id = ? and user_id = ? and status = 'draft'
                                  and exists (select 1 from projects p where p.id = grams.project_id and p.expires_at > now())
                                returning id"
                               [(:start-label d) (json/write (:stickies d)) (:curve-on d) (:pins-only d)
                                (:project-id params) (:id u)]))
          (ok {:ok true})
          (http/json 409 {:error "This Gram is marked done or isn't yours. Reopen it to edit."}))
        (http/json 400 {:error "That save had something unexpected in it."})))))

(defn mark-done
  "I'm done: the Researcher can now see this Gram."
  [req]
  (let [[user m] (interviewee-and-project req)]
    (db/query "update grams set status = 'done', done_at = now() where project_id = ? and user_id = ?" [(:id m) (:id user)])
    (ok {:status "done"})))

(defn reopen
  "Reopen to edit. The Researcher can't see the Gram again until it's done."
  [req]
  (let [[user m] (interviewee-and-project req)]
    (db/query "update grams set status = 'draft', done_at = null where project_id = ? and user_id = ?" [(:id m) (:id user)])
    (ok {:status "draft"})))

(defn walkthrough-seen [req]
  (let [[user m] (interviewee-and-project req)]
    (db/query "update participants set walkthrough_seen_at = now() where project_id = ? and user_id = ?" [(:id m) (:id user)])
    (ok {:ok true})))

(defn leave-project
  "Deletes the Interviewee's Gram and takes them out of the Project."
  [req]
  (let [[user m] (interviewee-and-project req)]
    (delete-gram-and-leave! (:id m) (:id user))
    (ok {:redirect "/g?left=1"})))

;; ---------- Retrogram ----------
;; Any account's own Gram for a year. Only its owner ever sees it.

(defn- this-year [] (.getValue (java.time.Year/now)))

(defn- retro-year
  "The year in the address, if a Retrogram can be made for it; otherwise a 404."
  [{:keys [params]}]
  (let [year (parse-long (s (:year params)))]
    (if (retrogram/year-ok? year (this-year)) year (not-found!))))

(defn my-retrograms [req]
  (let [user (auth/require-user req)]
    (ok {:retrograms (db/query "select year, updated_at, expires_at, jsonb_array_length(stickies) as sticky_count
                                from retrograms where user_id = ? and expires_at > now() order by year desc" [(:id user)])})))

(defn start-retrogram
  "Makes the signed-in person's Retrogram for a year, unless they have one already."
  [{:keys [body] :as req}]
  (let [user (auth/require-user req)
        year (:year body)]
    (if-not (retrogram/year-ok? year (this-year))
      (http/json 400 {:error "Choose a year from the list."})
      (do
        ;; An expired one that hasn't been swept yet makes way for the new one.
        (db/query "delete from retrograms where user_id = ? and year = ? and expires_at <= now()" [(:id user) year])
        (db/query (str "insert into retrograms (user_id, year, expires_at) values (?, ?, " retention/expiry-sql ")
                        on conflict do nothing") [(:id user) year])
        (ok {:redirect (str "/y/" year)})))))

(defn get-retrogram [req]
  (let [user (auth/require-user req)
        year (retro-year req)]
    (ok {:retrogram (or (some-> (db/query-one "select year, stickies, curve_on, pins_only, expires_at from retrograms
                                                where user_id = ? and year = ? and expires_at > now()" [(:id user) year])
                                (update :stickies db/stickies))
                        (not-found!))})))

(defn save-retrogram
  "Replaces the signed-in person's Retrogram for the year, as their editor autosaves it."
  [{:keys [body] :as req}]
  (let [u (auth/current-user req)
        year (retro-year req)]
    (if (or (not u) (:must-change-password u))
      (http/json 401 {:error "Sign in again to keep saving."})
      (if-let [d (doc/parse-doc body)]
        (if (db/query-one "update retrograms set stickies = ?::jsonb, curve_on = ?, pins_only = ?, updated_at = now()
                           where user_id = ? and year = ? and expires_at > now() returning id"
                          [(json/write (:stickies d)) (:curve-on d) (:pins-only d) (:id u) year])
          (ok {:ok true})
          (http/json 409 {:error "This Retrogram has been deleted."}))
        (http/json 400 {:error "That save had something unexpected in it."})))))

(defn renew-retrogram
  "Restarts the Retrogram's countdown: it's now deleted 30 days from now."
  [req]
  (let [user (auth/require-user req)
        year (retro-year req)]
    (ok (or (db/query-one (str "update retrograms set expires_at = " retention/expiry-sql "
                                where user_id = ? and year = ? and expires_at > now() returning expires_at")
                          [(:id user) year])
            (not-found!)))))

(defn delete-retrogram [req]
  (let [user (auth/require-user req)
        year (retro-year req)]
    (db/query "delete from retrograms where user_id = ? and year = ?" [(:id user) year])
    (ok {:redirect (str (auth/home-for user) "?retro-deleted=" year)})))

;; Handlers are named by var (#'), so re-evaluating one at the REPL changes the running server.
(def routes
  [[:get "/api/me" #'me]
   [:post "/api/sign-in" #'sign-in]
   [:post "/api/sign-up" #'sign-up]
   [:post "/api/sign-out" #'sign-out]
   [:post "/api/account/password" #'change-password]
   [:delete "/api/account" #'delete-account]

   [:get "/api/invite/:token" #'invite]
   [:post "/api/invite/:token/new" #'join-new]
   [:post "/api/invite/:token/existing" #'join-existing]
   [:post "/api/invite/:token/join" #'join-signed-in]

   [:get "/api/projects" #'list-projects]
   [:post "/api/projects" #'create-project]
   [:get "/api/projects/:id" #'get-project]
   [:put "/api/projects/:id" #'update-project]
   [:post "/api/projects/:id/invite" #'replace-invite]
   [:delete "/api/projects/:id" #'delete-project]
   [:post "/api/projects/:id/renew" #'renew]
   [:post "/api/projects/:id/people/:user-id/reset-password" #'reset-password]
   [:delete "/api/projects/:id/people/:user-id" #'delete-participant]
   [:post "/api/projects/:id/people/:user-id/reopen" #'reopen-gram]
   [:put "/api/projects/:id/people/:user-id/color" #'set-person-color]
   [:get "/api/projects/:id/grams" #'done-grams]
   [:put "/api/projects/:id/grams/:gram-id/colors/:sticky-id" #'set-sticky-color]

   [:get "/api/my/projects" #'my-projects]
   [:get "/api/my/projects/:id" #'my-gram]
   [:post "/api/my/projects/:id/done" #'mark-done]
   [:post "/api/my/projects/:id/reopen" #'reopen]
   [:post "/api/my/projects/:id/walkthrough-seen" #'walkthrough-seen]
   [:delete "/api/my/projects/:id" #'leave-project]
   [:put "/api/grams/:project-id" #'autosave]

   [:get "/api/retrograms" #'my-retrograms]
   [:post "/api/retrograms" #'start-retrogram]
   [:get "/api/retrograms/:year" #'get-retrogram]
   [:put "/api/retrograms/:year" #'save-retrogram]
   [:post "/api/retrograms/:year/renew" #'renew-retrogram]
   [:delete "/api/retrograms/:year" #'delete-retrogram]])
