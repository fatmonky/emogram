(ns emogram.client.pages.researcher
  "The home page of an account that can run Projects (an Individual until it does): its
  Retrograms and Projects. And one Project: when it's deleted, its invite link,
  Interviewees, and Primer."
  (:require ["react" :as react]
            [emogram.client.api :as api]
            [emogram.client.pages.retrogram :refer [deleted-note retrograms-card]]
            [emogram.client.router :refer [link]]
            [emogram.client.ui :as ui :refer [field]]
            [emogram.gram.copy :as copy]
            [emogram.gram.palette :refer [color-for]]
            [emogram.gram.retention :as retention]
            [promesa.core :as p]))

(defn- project-form
  "Creates a Project, or saves its name and Primer. `on-saved` gets the server's answer."
  [{:keys [method path initial new? on-saved]}]
  (let [[{:keys [error saved pending]} set-state] (react/useState {})]
    [:form.stack {:on-submit (fn [^js e]
                               (.preventDefault e)
                               (set-state {:pending true})
                               (let [values (ui/form-values (.-currentTarget e))]
                                 (p/let [{:keys [ok body]} (api/send! method path values)]
                                 (cond
                                   (not ok) (set-state {:error (:error body)})
                                   (:redirect body) (api/follow! body)
                                   :else (do (set-state {:saved true}) (when on-saved (on-saved body)))))))}
     [field {:label "Project name"}
      [:input {:name "name" :required true :max-length 120 :default-value (:name initial) :placeholder "e.g. Starting at the agency"}]]
     [field {:label "Primer" :hint "Every Interviewee in this Project sees this at the top of their Gram while they fill it in."}
      [:textarea {:name "primer" :required true :max-length 1200 :default-value (or (:primer initial) copy/default-primer)}]]
     (when new?
       [:<>
        [:p.small.muted copy/project-retention-note]
        [:label.check [:input {:type "checkbox" :name "consent" :required true}] [:span copy/researcher-consent-confirmation]]])
     [ui/error-text error]
     (when saved [:p.small {:role "status"} "Saved."])
     [:div.row
      [:button.btn.primary {:disabled pending} (cond pending "Saving…" new? "Create Project" :else "Save changes")]]]))

(defn- confirm-button
  "A button that asks before it acts. `confirm` is the question; `run` returns a promise."
  [{:keys [label confirm-label confirm danger primary run class]}]
  (let [[confirming set-confirming] (react/useState false)
        [pending set-pending] (react/useState false)]
    (if-not confirming
      [:button {:type "button" :class (or class "btn quiet small") :on-click #(set-confirming true)} label]
      [:span.row.small
       confirm
       [:button {:type "button" :class (str "btn small " (cond danger "danger" primary "primary" :else ""))
                 :disabled pending
                 :on-click (fn [] (set-pending true) (p/finally (run) (fn [& _] (set-pending false) (set-confirming false))))}
        confirm-label]
       [:button.btn.quiet.small {:type "button" :on-click #(set-confirming false)} "Cancel"]])))

(defn- projects-table
  "Each Project with its countdown, and a way to delete it now."
  [projects reload]
  (let [[error set-error] (react/useState nil)]
    [:div.card
     [:div.tablewrap
      [:table
       [:thead [:tr [:th "Project"] [:th "Created"] [:th "Automatic deletion"] [:th [:span.sr-only "Delete"]]]]
       (into [:tbody]
             (for [{:keys [id name created-at expires-at]} projects]
               ^{:key id}
               [:tr [:td [link {:href (str "/r/p/" id)} name]] [:td.small.muted (ui/format-date created-at)]
                [:td [ui/expiry-badge {:expires-at expires-at}]]
                [:td.right
                 [confirm-button {:label "Delete…" :class "btn small danger" :danger true :confirm-label "Delete"
                                  :confirm (str "Delete \"" name "\" and everything in it now? This can't be undone.")
                                  :run #(p/let [{:keys [ok body]} (api/send! :delete (str "/api/projects/" id))]
                                          (if ok
                                            (p/do (reload) (api/follow! body))
                                            (set-error (:error body))))}]]]))]]
     [ui/error-text error]]))

(defn- new-project-card []
  [:div.card {:style {:max-width 720}}
   [:h2 "New Project"]
   [project-form {:method :post :path "/api/projects" :new? true}]])

(defn home-page
  "Projects first once there are some. Before that the account is an Individual's: its
  Retrograms come first, with the way to start a Project below."
  [props]
  (ui/use-title "Home")
  (let [{:keys [data loading] :as load} (api/use-load "/api/projects")
        projects (:projects data)]
    [ui/page {}
     [deleted-note props]
     (when (= "1" (get-in props [:query :project-deleted]))
       [:p.notice {:role "status"} "The Project was deleted, with everything in it."])
     (cond
       loading [ui/loading]
       (:error load) [ui/load-error load]
       (seq projects)
       [:<>
        [ui/small-screen-note]
        [:h1 "Your Projects"]
        [projects-table projects (:reload load)]
        [new-project-card]
        [retrograms-card {}]]
       :else
       [:<>
        [retrograms-card {:level :h1}]
        [:h2 "Your Projects"]
        [:p.muted "Running research with a group? Create a Project, then send its invite link to your Interviewees. Each fills in their own Gram, and you compare them in the Overlay."]
        [new-project-card]])]))

(defn- deletion-card
  "How long until the Project is deleted, counting down by the day, and the way to restart
  the countdown."
  [{:keys [project-id expires-at on-renewed]}]
  (ui/use-hourly-tick)
  (let [[{:keys [pending error renewed]} set-state] (react/useState {})
        {:keys [days date soon]} (ui/expiry expires-at)]
    [:section.card {:aria-labelledby "deletion-title"}
     [:h2 {:id "deletion-title"} "Automatic deletion"]
     [:div {:class ["countdown" (when soon "soon")]}
      [:div.stack {:style {:gap 2}}
       [:span.days (if (zero? days) "Today" days)]
       [:span.small.muted (case days 0 "" 1 "day left" "days left")]]
      [:p {:style {:flex "1 1 320px"}}
       "On " [:strong date] ", this Project and everything in it is deleted for good: the invite link, every Interviewee's Gram, and the accounts of Interviewees who aren't in another of your Projects. Your Interviewees see this date too. Files you've already exported aren't affected."]]
     [:div.row
      [:button.btn {:type "button" :disabled pending
                    :on-click (fn []
                                (set-state {:pending true})
                                (p/let [{:keys [ok body]} (api/send! :post (str "/api/projects/" project-id "/renew"))]
                                  (if ok
                                    (do (on-renewed (:expires-at body)) (set-state {:renewed true}))
                                    (set-state {:error (:error body)}))))}
       (if pending "Resetting…" (str "Reset to " retention/days " days"))]
      [:span.small.muted (str "Starts the " retention/days "-day countdown again from today.")]
      (when renewed [:span.small {:role "status"} (str "Done: now deleted on " date ".")])
      [ui/error-text error]]
     [:div.row
      [confirm-button {:label "Delete this Project now…" :class "btn danger" :danger true :confirm-label "Delete this Project"
                       :confirm "Delete this Project and everything in it now, as above? This can't be undone."
                       :run #(p/let [{:keys [ok body]} (api/send! :delete (str "/api/projects/" project-id))]
                               (if ok (api/follow! body) (set-state {:error (:error body)})))}]
      [:span.small.muted "Once you've exported what you need, you don't have to wait."]]]))

(defn- reset-password-button [project-id {:keys [user-id display-name]}]
  (let [[result set-result] (react/useState nil)]
    (cond
      (:temporary result)
      [:div.stack.small {:style {:gap 4}}
       [:span "Temporary password for " display-name " (shown once):"]
       [ui/copy-field {:value (:temporary result) :label (str "Temporary password for " display-name)}]
       [:span.muted "They'll choose their own when they sign in."]]

      (:error result) [:span.error (:error result)]

      :else
      [confirm-button {:label "Reset password" :class "btn small" :primary true :confirm-label "Reset"
                       :confirm (str "Sign " display-name " out and give them a temporary password?")
                       :run #(p/let [{:keys [body]} (api/send! :post (str "/api/projects/" project-id "/people/" user-id "/reset-password"))]
                               (set-result body))}])))

(defn- people-table [project-id people reload]
  [:div.tablewrap
   [:table
    [:thead [:tr [:th "Name"] [:th "Username"] [:th "Gram"] [:th "Last change"] [:th]]]
    (into [:tbody]
          (for [{:keys [participant-id user-id username display-name color-index gram-id status sticky-count updated-at done-at] :as person} people]
            ^{:key participant-id}
            [:tr
             [:td [:span.swatch {:style {"--c" (color-for color-index)}}] display-name]
             [:td.mono.small username]
             [:td (if (= "done" status)
                    [link {:href (str "/r/p/" project-id "/gram/" gram-id) :class "pill done"} "Done · view"]
                    [:span.pill (if (pos? sticky-count) (str "In progress · " sticky-count " Stickies") "Not started")])]
             [:td.small.muted (ui/format-when (if (= "done" status) done-at updated-at))]
             [:td [:div.row {:style {:justify-content "flex-end"}}
                   (when (= "done" status)
                     [confirm-button {:label "Reopen…" :class "btn small" :primary true :confirm-label "Reopen"
                                      :confirm (str "Send " display-name "'s Gram back to them to change? You won't see it until they press \"I'm done\" again.")
                                      :run #(p/do (api/send! :post (str "/api/projects/" project-id "/people/" user-id "/reopen")) (reload))}])
                   [reset-password-button project-id person]
                   [confirm-button {:label "Remove…" :danger true :confirm-label "Remove"
                                    :confirm (str "Remove " display-name " from this Project? Their Gram is deleted, and so is their account if they're in no other Project and have no Retrogram. This can't be undone.")
                                    :run #(p/do (api/send! :delete (str "/api/projects/" project-id "/people/" user-id)) (reload))}]]]]))]])

(defn project-page [{:keys [project-id]}]
  (let [{:keys [data loading reload set-data] :as load} (api/use-load (str "/api/projects/" project-id))
        {:keys [project people]} data
        done (count (filter #(= "done" (:status %)) people))]
    (ui/use-title (or (:name project) "Project"))
    [ui/page {}
     [ui/small-screen-note]
     [:div.row [link {:href "/r" :class "small"} "← Projects"]]
     (cond
       (and loading (not data)) [ui/loading]
       (:error load) [ui/load-error load]
       :else
       [:<>
        [:div.row
         [:h1 (:name project)]
         [:span.spacer]
         [link {:href (str "/r/p/" project-id "/overlay") :class "btn primary"} (str "Open Overlay (" done " done)")]]

        [deletion-card {:project-id project-id :expires-at (:expires-at project)
                        :on-renewed (fn [t] (set-data (fn [d] (assoc-in d [:project :expires-at] t))))}]

        [:div.card
         [:h2 "Invite link"]
         [:p.small.muted "Send this to your Interviewees. Each one creates their own account and sees only their own Gram."]
         [ui/copy-field {:value (:invite-url project) :label "Invite link"}]
         [:div [confirm-button {:label "Replace link…" :danger true :confirm-label "Replace link"
                                :confirm "The current link will stop working."
                                :run #(p/let [{:keys [ok body]} (api/send! :post (str "/api/projects/" project-id "/invite"))]
                                        (when ok (set-data (fn [d] (assoc-in d [:project :invite-url] (:invite-url body))))))}]]]

        [:div.card
         [:h2 "Interviewees"]
         (if (empty? people)
           [:p.muted "Nobody has joined yet."]
           [people-table project-id people reload])
         [:p.small.muted "You see a Gram only after its Interviewee presses \"I'm done\". If they reopen it, it's hidden again until they finish."]]

        [:div.card {:style {:max-width 720}}
         [:h2 "Name and Primer"]
         ^{:key (:id project)}
         [project-form {:method :put :path (str "/api/projects/" project-id) :initial project
                        :on-saved (fn [_] (reload))}]]])]))
