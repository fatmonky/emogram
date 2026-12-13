(ns emogram.client.pages.retrogram
  "Retrograms: the list on every account's home page, starting one, and the page for one."
  (:require ["react" :as react]
            [emogram.client.api :as api]
            [emogram.client.gram.retro :refer [retro-editor]]
            [emogram.client.router :refer [link]]
            [emogram.client.ui :as ui]
            [emogram.gram.retrogram :as retrogram]
            [promesa.core :as p]))

(defn suggested-year
  "The year someone most likely means by \"my Retrogram\" today."
  []
  (let [now (js/Date.)] (retrogram/default-year (.getFullYear now) (inc (.getMonth now)))))

(defn start!
  "Starts (or, if it exists, opens) the signed-in person's Retrogram for `year`. A promise
  of the API's response, whose body says where to go."
  [year]
  (api/send! :post "/api/retrograms" {:year year}))

(defn- start-form
  "Starts a Retrogram for a year the person hasn't done yet. With none yet, it's the card's
  main button; after that it waits behind a link, so it can't be mistaken for opening one."
  [{:keys [done-years]}]
  (let [now (js/Date.)
        this-year (.getFullYear now)
        free (remove (set done-years) (retrogram/years this-year))
        suggested (retrogram/default-year this-year (inc (.getMonth now)))
        [year set-year] (react/useState nil)
        year (if (some #{year} free) year (if (some #{suggested} free) suggested (first free)))
        [{:keys [pending error]} set-state] (react/useState {})
        form [:form.row {:on-submit (fn [^js e]
                                      (.preventDefault e)
                                      (set-state {:pending true})
                                      (p/let [{:keys [ok body]} (start! year)]
                                        (if ok (api/follow! body) (set-state {:error (:error body)}))))}
              [:label.row.small "Year"
               (into [:select.input {:value year :on-change #(set-year (js/parseInt (.. % -target -value) 10))}]
                     (for [y free] ^{:key y} [:option {:value y} y]))]
              [:button.btn {:class (when (empty? done-years) "primary") :disabled pending} (str "Start my " year " Retrogram")]
              [ui/error-text error]]]
    (when (seq free)
      (if (empty? done-years)
        form
        [:details.start-another
         [:summary.small "Start a Retrogram for another year"]
         [:div {:style {:margin-top 10}} form]]))))

(defn- retro-row
  "One Retrogram in the list: a link to it, how full it is, when it's deleted, and a way to
  delete it now, which asks first."
  [{:keys [retro on-deleted]}]
  (let [{:keys [year sticky-count expires-at]} retro
        [{:keys [confirming pending error]} set-state] (react/useState {})]
    [:li.stack {:style {:gap 6}}
     [:div.row
      [link {:href (str "/y/" year)} (str year " Retrogram")]
      [:span.small.muted (case sticky-count 0 "No Stickies yet" 1 "1 Sticky" (str sticky-count " Stickies"))]
      [ui/expiry-badge {:expires-at expires-at}]
      (when-not confirming
        [:button.btn.quiet.small {:type "button" :on-click #(set-state {:confirming true})
                                  :aria-label (str "Delete my " year " Retrogram")}
         "Delete"])]
     (when confirming
       [:div.row.small.confirm {:role "group" :aria-label (str "Delete my " year " Retrogram?")}
        [:span (str "Delete your " year " Retrogram? This can't be undone.")]
        [:button.btn.danger.small
         {:type "button" :disabled pending
          :on-click (fn []
                      (set-state {:confirming true :pending true})
                      (p/let [{:keys [ok body]} (api/send! :delete (str "/api/retrograms/" year))]
                        (if ok
                          (on-deleted year)
                          (set-state {:confirming true :error (or (:error body) "Couldn't delete it.")}))))}
         (str "Delete my " year " Retrogram")]
        [:button.btn.quiet.small {:type "button" :on-click #(set-state {})} "Cancel"]
        [ui/error-text error]])]))

(defn retrograms-card
  "The person's Retrograms, with a way to start one and to delete each. `level` is the heading's tag."
  [{:keys [level] :or {level :h2}}]
  (let [{:keys [data loading set-data] :as load} (api/use-load "/api/retrograms")
        [deleted set-deleted] (react/useState nil)
        retros (:retrograms data)]
    [:section.card.stack
     [level "Your Retrograms"]
     [:p.muted "A Retrogram is your own Gram for a year: a Sticky for each moment that stood out, from January to December, placed as high or as low as it felt. Only you can see it."]
     (cond
       loading [ui/loading]
       (:error load) [ui/load-error load]
       :else
       [:<>
        (when deleted [:p.notice {:role "status"} (str "Your " deleted " Retrogram was deleted.")])
        (when (seq retros)
          (into [:ul.plain.stack]
                (for [r retros]
                  ^{:key (:year r)}
                  [retro-row {:retro r
                              :on-deleted (fn [year]
                                            (set-deleted year)
                                            (set-data (fn [d] (update d :retrograms (fn [rs] (vec (remove #(= year (:year %)) rs)))))))}])))
        [start-form {:done-years (map :year retros)}]])]))

(defn deleted-note
  "Says a Retrogram was deleted, after its owner deleted it."
  [{:keys [query]}]
  (when-let [year (:retro-deleted query)]
    [:p.notice {:role "status"} (str "Your " year " Retrogram was deleted.")]))

(defn retro-page [{:keys [year]}]
  (ui/use-title (str year " Retrogram"))
  (let [{:keys [data loading] :as load} (api/use-load (str "/api/retrograms/" year))]
    [ui/page {}
     [:div.row [link {:href (api/home-for (:user @api/session)) :class "small"} "← Home"]]
     [:h1 (str "Your " year " Retrogram")]
     (cond
       loading [ui/loading]
       (:error load) [ui/load-error load]
       :else ^{:key year} [retro-editor data])]))
