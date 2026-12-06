(ns emogram.client.gram.retro
  "A Retrogram's editor: the person's own Gram for one year, from 1 January to 31 December,
  saved as they go. Nobody else ever sees it."
  (:require ["react" :as react]
            [emogram.client.api :as api]
            [emogram.client.export :refer [export-button]]
            [emogram.client.gram.board :refer [board]]
            [emogram.client.gram.editor :as ed]
            [emogram.client.ui :as ui]
            [emogram.gram.retention :as retention]
            [emogram.gram.retrogram :as retrogram]
            [promesa.core :as p]))

(defn- today-u
  "Where today falls in `year`, 0 to 1, or nil if it's another year."
  [year]
  (let [now (js/Date.now)
        start (.getTime (js/Date. year 0 1))
        end (.getTime (js/Date. (inc year) 0 1))]
    (when (< start now end) (/ (- now start) (- end start)))))

(defn- renew-button
  "Restarts the countdown to deletion."
  [{:keys [year on-renewed]}]
  (let [[pending set-pending] (react/useState false)]
    [:button.btn.quiet.small
     {:type "button" :disabled pending
      :on-click (fn []
                  (set-pending true)
                  (p/let [{:keys [ok body]} (api/send! :post (str "/api/retrograms/" year "/renew"))]
                    (set-pending false)
                    (when ok (on-renewed (:expires-at body)))))}
     (str "Reset to " retention/days " days")]))

(defn- delete-retrogram [{:keys [year]}]
  (let [[pending set-pending] (react/useState false)]
    [:details.leave
     [:summary.small.muted "Delete my Retrogram"]
     [:div.stack.small {:style {:margin-top 8}}
      [:p (str "This deletes your " year " Retrogram. It can't be undone. Files you've already exported aren't affected.")]
      [:div [:button.btn.danger.small
             {:disabled pending
              :on-click (fn []
                          (set-pending true)
                          (p/let [{:keys [ok body]} (api/send! :delete (str "/api/retrograms/" year))]
                            (if ok (api/follow! body) (set-pending false))))}
             "Delete my Retrogram"]]]]))

(defn retro-editor [{:keys [retrogram]}]
  (let [{:keys [year]} retrogram
        [doc set-doc] (react/useState (assoc (select-keys retrogram [:stickies :curve-on :pins-only]) :start-label ""))
        [expires-at set-expires-at] (react/useState (:expires-at retrogram))
        [selected-id set-selected-id] (react/useState nil)
        [draw-key set-draw-key] (react/useState 0)
        to-chart-ref (react/useRef nil)
        [save] (ed/use-autosave (str "/api/retrograms/" year) doc)
        {:keys [edit] :as sticky-edit} (ed/use-sticky-edit doc set-doc true selected-id set-selected-id)
        months (retrogram/month-ticks year)
        labels {:start-label (str "1 Jan " year) :end-label "31 Dec"}
        title (str "My " year " Retrogram")]
    [:div.stack.editor
     [ed/primer-box {:eyebrow (str "Retrogram · " year) :text (retrogram/prompt year)
                     :badge [:span.row
                             [ui/expiry-badge {:expires-at expires-at :subject "Your Retrogram is deleted"}]
                             [renew-button {:year year :on-renewed set-expires-at}]]}]
     [:div.toolbar.row
      [ed/sticky-tools (merge sticky-edit {:doc doc :set-doc set-doc :set-draw-key set-draw-key :to-chart-ref to-chart-ref})]
      [:span.spacer]
      [ed/save-status save]
      [export-button
       {:items [{:key "mine" :label title :anon-allowed false
                 :file-base (constantly (str "retrogram-" year))
                 :build (fn [_]
                          (merge {:kind :gram :title title :subtitle (str "1 January to 31 December " year)
                                  :anon false :exported-on (ui/today) :primer (retrogram/prompt year) :color "#2346a8"
                                  :months months}
                                 (ed/export-doc doc)
                                 labels))}]}]]
     ed/edit-hint
     [:p.rotate-hint.notice.small "On a phone, turn it sideways to see your whole Retrogram."]
     [:div.board-scroll
      [board (merge doc labels {:months months :today-u (today-u year) :edit edit :draw-key draw-key
                                :label (str "Your " year " Retrogram") :to-chart-ref to-chart-ref})]]
     [delete-retrogram {:year year}]]))
