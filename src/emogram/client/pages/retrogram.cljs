(ns emogram.client.pages.retrogram
  "Retrograms: the list on every account's home page, starting one, and the page for one."
  (:require ["react" :as react]
            [emogram.client.api :as api]
            [emogram.client.gram.retro :refer [retro-editor]]
            [emogram.client.router :refer [link]]
            [emogram.client.ui :as ui]
            [emogram.gram.retrogram :as retrogram]
            [promesa.core :as p]))

(defn- start-form
  "Starts a Retrogram for a year the person hasn't done yet."
  [{:keys [done-years]}]
  (let [now (js/Date.)
        this-year (.getFullYear now)
        free (remove (set done-years) (retrogram/years this-year))
        suggested (retrogram/default-year this-year (inc (.getMonth now)))
        [year set-year] (react/useState (if (some #{suggested} free) suggested (first free)))
        [{:keys [pending error]} set-state] (react/useState {})]
    (when (seq free)
      [:form.row {:on-submit (fn [^js e]
                               (.preventDefault e)
                               (set-state {:pending true})
                               (p/let [{:keys [ok body]} (api/send! :post "/api/retrograms" {:year year})]
                                 (if ok (api/follow! body) (set-state {:error (:error body)}))))}
       [:label.row.small "Year"
        (into [:select.input {:value year :on-change #(set-year (js/parseInt (.. % -target -value) 10))}]
              (for [y free] ^{:key y} [:option {:value y} y]))]
       [:button.btn.primary {:disabled pending} (str "Start my " year " Retrogram")]
       [ui/error-text error]])))

(defn retrograms-card
  "The person's Retrograms, with a way to start one. `level` is the heading's tag."
  [{:keys [level] :or {level :h2}}]
  (let [{:keys [data loading] :as load} (api/use-load "/api/retrograms")
        retros (:retrograms data)]
    [:section.card.stack
     [level "Your Retrograms"]
     [:p.muted "A Retrogram is your own Gram for a year: a Sticky for each moment that stood out, from January to December, placed as high or as low as it felt. Only you can see it."]
     (cond
       loading [ui/loading]
       (:error load) [ui/load-error load]
       :else
       [:<>
        (when (seq retros)
          (into [:ul.plain]
                (for [{:keys [year sticky-count expires-at]} retros]
                  ^{:key year}
                  [:li.row [link {:href (str "/y/" year)} (str year " Retrogram")]
                   [:span.small.muted (case sticky-count 0 "No Stickies yet" 1 "1 Sticky" (str sticky-count " Stickies"))]
                   [ui/expiry-badge {:expires-at expires-at}]])))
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
