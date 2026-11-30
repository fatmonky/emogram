(ns emogram.client.gram.view
  "A completed Gram, read-only, as the Researcher sees it: show the curve, colour Stickies, export."
  (:require ["react" :as react]
            [clojure.string :as str]
            [emogram.client.api :as api]
            [emogram.client.export :refer [export-button]]
            [emogram.client.gram.board :refer [board]]
            [emogram.client.ui :as ui]
            [emogram.gram.sticky-colors :as colors]
            [promesa.core :as p]))

(defn color-picker
  "A row of paper swatches for colouring one Sticky."
  [{:keys [value on-change disabled]}]
  (into [:div.swatch-row {:role "radiogroup" :aria-label "Sticky colour"}]
        (for [[k {:keys [label]}] colors/colors]
          ^{:key k} [:button.swatch-btn {:type "button" :role "radio" :aria-checked (= value k) :aria-label label :title label
                                         :style (colors/css-vars k) :disabled disabled :on-click #(on-change k)}])))

(defn use-sticky-colors
  "The Researcher's Sticky colours per Gram, {gram-id {sticky-id colour}}, saved as they change.
  Returns [colours set-colour! error]; a colour that can't be saved is put back."
  [project-id initial]
  (let [[colors set-colors] (react/useState initial)
        [error set-error] (react/useState nil)
        recolour (fn [gram-id sticky-id c]
                   (let [before (get colors gram-id {})]
                     (set-colors #(update % gram-id (fn [m] (colors/with-color (or m {}) sticky-id c))))
                     (set-error nil)
                     (p/let [{:keys [ok body]} (api/send! :put (str "/api/projects/" project-id "/grams/" gram-id "/colors/" (js/encodeURIComponent sticky-id))
                                                          {:color c})]
                       (when-not ok
                         (set-colors #(assoc % gram-id before))
                         (set-error (or (:error body) "Couldn't save the colour."))))))]
    [colors recolour error]))

(defn- clip [t] (if (> (count t) 48) (str (subs t 0 47) "…") t))

(defn gram-view [{:keys [project gram name anon-name color]}]
  (let [{project-id :id project-name :name primer :primer} project
        {:keys [gram-id stickies start-label curve-on pins-only done-at]} gram
        ;; The Researcher can lay a curve over any Gram. This changes only their view and export.
        [curve set-curve] (react/useState curve-on)
        enough-pins (>= (count stickies) 2)
        ;; Colours are the Researcher's own coding of the Gram; the Interviewee never sees them.
        [all-colors recolour error] (use-sticky-colors project-id {gram-id (into {} (:sticky-colors gram))})
        note-colors (get all-colors gram-id {})
        [picked set-picked] (react/useState nil)
        picked-sticky (some #(when (= picked (:id %)) %) stickies)
        start (if (str/blank? start-label) "—" start-label)]
    [:div.stack
     [:div.row
      [:h1 (str name "'s Gram")]
      [:span.spacer]
      [:label.check {:style {:align-items "center"} :title (when-not enough-pins "A curve needs at least two Stickies")}
       [:input {:type "checkbox" :checked (and curve enough-pins) :disabled (not enough-pins)
                :on-change #(set-curve (.. % -target -checked))}]
       " Show curve"]
      [export-button
       {:items [{:key "gram" :label (str name "'s Gram") :anon-allowed true
                 :file-base (fn [a] (str (if a anon-name name) " gram"))
                 :build (fn [a] {:kind :gram :title (str (if a anon-name name) "'s Gram")
                                 :subtitle (str project-name " · Starts: \"" start "\"")
                                 :anon a :exported-on (ui/today) :primer primer :start-label start-label
                                 :stickies stickies :curve-on (and curve enough-pins) :pins-only pins-only
                                 :color color :sticky-colors note-colors})}]}]]
     [:p.small.muted "Starts: \"" start "\"" (when done-at (str " · Done " (ui/format-when done-at)))]
     [:div.colour-bar {:aria-live "polite"}
      (if picked-sticky
        [:<>
         [:span.small "Colour for " [:strong "“" (clip (if (str/blank? (:text picked-sticky)) "(empty Sticky)" (str/trim (:text picked-sticky)))) "”"]]
         [color-picker {:value (get note-colors (:id picked-sticky) colors/default-color)
                        :on-change #(recolour gram-id (:id picked-sticky) %)}]
         [:button.btn.quiet.small {:type "button" :on-click #(set-picked nil)} "Done"]]
        [:span.small.muted "Click a Sticky to colour it, e.g. to mark themes. Only you see these colours, and exports from here include them."])
      (when error [:span.error.small {:role "alert"} error])]
     [board {:stickies (mapv #(assoc % :hidden false) stickies)
             :start-label start-label
             :curve-on (and curve enough-pins)
             :pins-only false
             :color color
             :label (str name "'s Gram")
             :note-colors note-colors
             :picked picked
             :on-pick set-picked}]
     [:p.small.muted "Every note is shown here, including any they hid. Exports keep hidden notes hidden, as they left them."
      (when (not= curve curve-on)
        (str " They " (if curve-on "had the curve on" "left the curve off") "; your choice here changes only your view and export."))]]))
