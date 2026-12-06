(ns emogram.client.pages.grams
  "Pages around Grams: the Interviewee's Grams and their own Gram; the Researcher's Overlay
  and one completed Gram."
  (:require [emogram.client.api :as api]
            [emogram.client.gram.editor :refer [editor]]
            [emogram.client.gram.view :refer [gram-view]]
            [emogram.client.overlay :refer [overlay]]
            [emogram.client.pages.retrogram :refer [deleted-note retrograms-card]]
            [emogram.client.router :refer [link]]
            [emogram.client.ui :as ui]
            [emogram.gram.palette :refer [color-for]]))

(defn g-home-page
  "The Interviewee's Projects and Retrograms. Signing in with just one Project, and no
  Retrogram, goes straight to its Gram unless `list` is asked for."
  [{:keys [query] :as props}]
  (ui/use-title "Your Grams")
  (let [left (= "1" (:left query))
        {:keys [data loading] :as load} (api/use-load "/api/my/projects")
        projects (:projects data)
        only (when (and (= 1 (count projects)) (not left) (not (:list query)) (not (:retro-deleted query)))
               (first projects))]
    (ui/use-redirect (when only (str "/g/" (:project-id only))))
    [ui/page {:narrow true}
     (when left [:p.notice {:role "status"} "Your Gram was deleted and you've left the Project."])
     [deleted-note props]
     [:h1 "Your Grams"]
     (cond
       (or loading only) [ui/loading]
       (:error load) [ui/load-error load]
       (empty? projects) [:p.muted "You're not in any Projects. To join one, open the invite link your Researcher sent you."]
       :else [:div.card
              (into [:ul.plain]
                    (for [{:keys [project-id name status expires-at]} projects]
                      ^{:key project-id}
                      [:li.row [link {:href (str "/g/" project-id)} name]
                       [:span {:class ["pill" (when (= "done" status) "done")]} (if (= "done" status) "Done" "In progress")]
                       [ui/expiry-badge {:expires-at expires-at}]]))])
     (when-not (or loading only) [retrograms-card {}])]))

(defn g-gram-page [{:keys [project-id]}]
  (ui/use-title "Your Gram")
  (let [{:keys [data loading] :as load} (api/use-load (str "/api/my/projects/" project-id))]
    [ui/page {}
     (cond
       loading [ui/loading]
       (:error load) [ui/load-error load]
       :else ^{:key project-id} [editor data])]))

(defn r-overlay-page [{:keys [project-id]}]
  (ui/use-title "Overlay")
  (let [{:keys [data loading] :as load} (api/use-load (str "/api/projects/" project-id "/grams"))
        {:keys [project]} data]
    [ui/page {}
     [ui/small-screen-note]
     (cond
       loading [ui/loading]
       (:error load) [ui/load-error load]
       :else [:<>
              [:div.row [link {:href (str "/r/p/" project-id) :class "small"} (str "← " (:name project))]]
              [:h1 "Overlay"]
              [:p.muted.small "Every completed Gram, the same width: each runs from that person's own start (left) to now (right)."]
              [overlay data]])]))

(defn r-gram-page [{:keys [project-id gram-id]}]
  (ui/use-title "Gram")
  (let [{:keys [data loading] :as load} (api/use-load (str "/api/projects/" project-id "/grams"))
        {:keys [project grams]} data
        index (first (keep-indexed (fn [i gr] (when (= gram-id (:gram-id gr)) i)) grams))
        gram (when index (nth grams index))]
    [ui/page {}
     [ui/small-screen-note]
     (cond
       loading [ui/loading]
       (:error load) [ui/load-error load]
       ;; not in this Project, or not done
       (not gram) [ui/not-found-card]
       :else [:<>
              [:div.row.small
               [link {:href (str "/r/p/" project-id)} (str "← " (:name project))]
               [link {:href (str "/r/p/" project-id "/overlay")} "Overlay"]]
              ^{:key gram-id}
              [gram-view {:project project :gram gram :name (:display-name gram)
                          :anon-name (str "Interviewee " (inc index)) :color (color-for (:color-index gram))}]])]))
