(ns emogram.client.pages.account
  "Signing in, signing up, choosing a password, and joining a Project from an invite link."
  (:require ["react" :as react]
            [emogram.client.api :as api]
            [emogram.client.pages.retrogram :as retro]
            [emogram.client.router :refer [link]]
            [emogram.client.ui :as ui :refer [field]]
            [emogram.gram.copy :as copy]
            [promesa.core :as p]))

(defn- use-form
  "Submitting a form to the API: {:error :pending :on-submit}. On success, follows the
  server's redirect; `on-ok` can handle other answers."
  [method path & [{:keys [on-ok]}]]
  (let [[state set-state] (react/useState {})]
    (assoc state
           :on-submit (fn [^js e]
                        (.preventDefault e)
                        (set-state {:pending true})
                        ;; Read the form now: React clears the event once this handler returns.
                        (let [values (ui/form-values (.-currentTarget e))]
                          (p/let [{:keys [ok body]} (api/send! method path values)]
                            (cond
                              (not ok) (set-state {:error (:error body)})
                              on-ok (do (set-state {}) (on-ok body))
                              (:redirect body) (api/follow! body)
                              :else (set-state {}))))))))

(defn- then-retrogram?
  "Whether the person came from the front page's retrospective button, so signing in or up
  should open their Retrogram."
  [query]
  (= "retrogram" (:then query)))

(defn- signed-in!
  "After signing in or up: opens the person's Retrogram when they asked for it (unless they
  must choose a password first), otherwise goes where the server said."
  [retrogram body]
  (if (and retrogram (not= "/account/password" (:redirect body)))
    (p/let [{:keys [ok] started :body} (retro/start! (retro/suggested-year))]
      (api/follow! (if ok started body)))
    (api/follow! body)))

(defn- retro-note [retrogram]
  (when retrogram
    [:p.notice {:role "status"} (str "Then your " (retro/suggested-year) " Retrogram opens straight away.")]))

(defn sign-in-page [{:keys [query]}]
  (ui/use-title "Sign in")
  (let [{:keys [user]} @api/session
        retrogram (then-retrogram? query)
        {:keys [error pending on-submit]} (use-form :post "/api/sign-in" {:on-ok #(signed-in! retrogram %)})]
    (ui/use-redirect (when user (api/home-for user)))
    [ui/page {:narrow true}
     [:div.card
      [:h1 "Sign in"]
      [retro-note retrogram]
      [:form.stack {:on-submit on-submit}
       [field {:label "Username"} [:input {:name "username" :auto-complete "username" :required true}]]
       [field {:label "Password"} [:input {:name "password" :type "password" :auto-complete "current-password" :required true}]]
       [ui/error-text error]
       [:button.btn.primary {:disabled pending} (if pending "Signing in…" "Sign in")]]
      [:p.small.muted "Joining a Project? Use the invite link your Researcher sent you. Forgotten your password? Ask your Researcher to reset it."]
      (when (:researcher-signup @api/session)
        [:p.small "New here? " [link {:href (if retrogram "/sign-up?then=retrogram" "/sign-up")} "Create an account"]])]]))

(defn sign-up-page [{:keys [query]}]
  (ui/use-title "Create an account")
  (let [{:keys [user researcher-signup]} @api/session
        retrogram (then-retrogram? query)
        {:keys [error pending on-submit]} (use-form :post "/api/sign-up" {:on-ok #(signed-in! retrogram %)})]
    (ui/use-redirect (when user (api/home-for user)))
    [ui/page {:narrow true}
     (if-not researcher-signup
       [:div.card
        [:h1 "Sign-up is closed"]
        [:p "Accounts on this Emogram are made by whoever runs it. Ask them for one."]
        [:p.small.muted "Joining a Project as an Interviewee? Open the invite link your Researcher sent you."]
        [:div.row [link {:href (if retrogram "/sign-in?then=retrogram" "/sign-in") :class "btn"} "Sign in"]]]
       [:div.card
        [:h1 "Create an account"]
        [retro-note retrogram]
        [:p "Look back on your year in a Retrogram: a Sticky for each moment that stood out, from January to December, placed as high or as low as it felt. Only you can see it."]
        [:p.muted "Running research? The same account can run Projects: write a Primer, invite Interviewees, and compare their Grams in the Overlay."]
        [:form.stack {:on-submit on-submit}
         [field {:label "Your name" :hint "If you run a Project, Interviewees see this on their invite."}
          [:input {:name "display-name" :auto-complete "name" :required true :max-length 80}]]
         [field {:label "Choose a username" :hint "3 to 32 characters: letters, numbers, dots, dashes or underscores."}
          [:input {:name "username" :auto-complete "username" :required true}]]
         [field {:label "Choose a password" :hint "At least 10 characters."}
          [:input {:name "password" :type "password" :auto-complete "new-password" :min-length 10 :required true}]]
         [field {:label "Password again"}
          [:input {:name "confirm" :type "password" :auto-complete "new-password" :required true}]]
         [ui/error-text error]
         [:button.btn.primary {:disabled pending} (if pending "Creating…" "Create account")]]
        [:p.small.muted "Joining a Project as an Interviewee? Use the invite link instead. Already have an account? "
         [link {:href (if retrogram "/sign-in?then=retrogram" "/sign-in")} "Sign in"]]])]))

(defn- delete-account-card [researcher]
  (let [{:keys [error pending on-submit]} (use-form :delete "/api/account")]
    [:div.card
     [:h2 "Delete your account"]
     [:details.leave
      [:summary.small.muted (if researcher "Delete my account and all my Projects" "Delete my account and my Grams")]
      [:form.stack.small {:on-submit on-submit :style {:margin-top 8}}
       (if researcher
         [:p "This deletes your account, your Retrograms, and every Project you run, with all of its Grams. Interviewees who aren't in another Project lose their accounts too. It can't be undone. Exports you've already made aren't affected."]
         [:p "This deletes your account, your Retrograms, and your Gram in every Project you've joined. It can't be undone. Copies your Researchers have already exported aren't affected."])
       [field {:label "Your password, to confirm"}
        [:input {:name "password" :type "password" :auto-complete "current-password" :required true}]]
       [ui/error-text error]
       [:div [:button.btn.danger.small {:disabled pending} (if pending "Deleting…" "Delete my account")]]]]]))

(defn password-page []
  (ui/use-title "Account")
  (let [{:keys [user]} @api/session
        temporary (:must-change-password user)
        {:keys [error pending on-submit]} (use-form :post "/api/account/password")]
    (ui/use-redirect (when-not user "/sign-in"))
    [ui/page {:narrow true}
     (when user
       [:div.card
        [:h1 (if temporary "Choose your own password" "Change your password")]
        (when temporary [:p.notice "You signed in with a temporary password. Choose your own to carry on."])
        [:form.stack {:on-submit on-submit}
         [field {:label (if temporary "Temporary password" "Current password")}
          [:input {:name "current" :type "password" :auto-complete "current-password" :required true}]]
         [field {:label "New password" :hint "At least 10 characters."}
          [:input {:name "password" :type "password" :auto-complete "new-password" :min-length 10 :required true}]]
         [field {:label "New password again"}
          [:input {:name "confirm" :type "password" :auto-complete "new-password" :required true}]]
         [ui/error-text error]
         [:button.btn.primary {:disabled pending} (if pending "Saving…" "Save new password")]]])
     (when (and user (not temporary))
       [delete-account-card (= "researcher" (:role user))])]))

(defn- consent-box [points]
  [:div.stack
   (into [:ul.plain.small] (for [pt points] ^{:key pt} [:li pt]))
   [:label.check [:input {:type "checkbox" :name "consent" :required true}]
    [:span "I've read this and agree to take part using Emogram."]]])

(defn- join-new-form [token consent]
  (let [{:keys [error pending on-submit]} (use-form :post (str "/api/invite/" token "/new"))]
    [:form.stack {:on-submit on-submit}
     [field {:label "Your name" :hint "Your Researcher sees this next to your Gram."}
      [:input {:name "display-name" :auto-complete "name" :required true :max-length 80}]]
     [field {:label "Choose a username" :hint "3 to 32 characters: letters, numbers, dots, dashes or underscores."}
      [:input {:name "username" :auto-complete "username" :required true}]]
     [field {:label "Choose a password" :hint "At least 10 characters. If you forget it, your Researcher can reset it."}
      [:input {:name "password" :type "password" :auto-complete "new-password" :min-length 10 :required true}]]
     [field {:label "Password again"}
      [:input {:name "confirm" :type "password" :auto-complete "new-password" :required true}]]
     [consent-box consent]
     [ui/error-text error]
     [:button.btn.primary {:disabled pending} (if pending "Joining…" "Create account and join")]]))

(defn- join-existing-form [token consent]
  (let [{:keys [error pending on-submit]} (use-form :post (str "/api/invite/" token "/existing"))]
    [:form.stack {:on-submit on-submit}
     [field {:label "Username"} [:input {:name "username" :auto-complete "username" :required true}]]
     [field {:label "Password"} [:input {:name "password" :type "password" :auto-complete "current-password" :required true}]]
     [consent-box consent]
     [ui/error-text error]
     [:button.btn {:disabled pending} (if pending "Joining…" "Sign in and join")]]))

(defn- join-signed-in-form [token consent display-name]
  (let [{:keys [error pending on-submit]} (use-form :post (str "/api/invite/" token "/join"))]
    [:form.stack {:on-submit on-submit}
     [:p "You're signed in as " [:strong display-name] "."]
     [consent-box consent]
     [ui/error-text error]
     [:button.btn.primary {:disabled pending} (if pending "Joining…" "Join this Project")]]))

(defn invite-page [{:keys [token]}]
  (ui/use-title "Join a Project")
  (let [{:keys [user]} @api/session
        {:keys [data loading] :as load} (api/use-load (str "/api/invite/" (js/encodeURIComponent token)))
        inv (:invite data)]
    [ui/page {:narrow true}
     (cond
       loading [ui/loading]
       (:error load) [ui/load-error load]
       (not inv) [:div.card
                  [:h1 "This invite link doesn't work"]
                  [:p "It may have been replaced with a new one. Ask your Researcher to send you the current link."]]
       :else
       (let [{:keys [project-name researcher-name expires-at]} inv
             consent (copy/interviewee-consent project-name researcher-name (:date (ui/expiry expires-at)))]
         [:<>
          [:div.card
           [:p.small.muted researcher-name " has invited you to"]
           [:h1 project-name]
           [:p "You'll make an emotional seismogram, a Gram: a chart of how you felt over time, with a note for each moment that stood out. Take your time. It saves as you go, so you can come back to it."]
           [:p.notice "A laptop gives you the most room, but a phone works too."]]
          (cond
            (= "researcher" (:role user))
            [:div.card [:p "You're signed in as a Researcher. Sign out first to join as an Interviewee."]]

            user
            [:div.card [:h2 "Join"] [join-signed-in-form token consent (:display-name user)]]

            :else
            [:<>
             [:div.card [:h2 "Create your account"] [join-new-form token consent]]
             [:div.card [:h2 "Already have an Emogram account?"] [join-existing-form token consent]]])]))]))
