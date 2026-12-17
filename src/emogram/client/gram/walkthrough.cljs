(ns emogram.client.gram.walkthrough
  "The first-visit walkthrough, with an animated example Gram. Replayable from How it works."
  (:require ["react" :as react]
            [emogram.client.gram.board :refer [board]]
            [emogram.client.gram.example :refer [example-gram]]))

(def ^:private steps
  [{:title "Here's an example"
    :body "This is how someone might fill in a Gram. Each Sticky is a moment. Higher means happier, lower means unhappier. The left edge is where they chose to start; the right edge is now."}
   {:title "Add your moments"
    :body "Click any spot on the chart to add a Sticky there, or drag ＋ Sticky onto it. Type a word or a paragraph, or leave it empty. The text shrinks to fit the note; drag its corner to make it bigger."}
   {:title "The pin is the moment"
    :body "Each Sticky has a pin. Drag the pin to change when and how you felt. Drag the note itself to move it out of the way; a dotted line keeps them joined. Hide notes if they get crowded."}
   {:title "Take your time"
    :body "Everything saves as you go, so you can stop and come back later. Press Draw my curve to join your pins. When you've finished, press I'm done. Your Researcher sees your Gram only then, and you can still reopen it."}])

(defn walkthrough [{:keys [on-close]}]
  (let [dialog (react/useRef nil)
        [step set-step] (react/useState 0)
        [replay set-replay] (react/useState 0)
        close #(some-> (.-current dialog) .close)
        {:keys [title body]} (steps step)
        last? (= step (dec (count steps)))]
    (react/useEffect (fn [] (some-> (.-current dialog) .showModal) js/undefined) #js [])
    [:dialog.walkthrough {:ref dialog :on-close on-close :aria-labelledby "wt-title"}
     [:div.stack
      [:p.small.muted (str "Step " (inc step) " of " (count steps))]
      [:h2 {:id "wt-title"} title]
      [:p body]
      (when (zero? step)
        [:div.wt-example
         ^{:key replay} [board (assoc example-gram :curve-on true :pins-only false :intro true :label "Example Gram")]])
      [:div.row
       (when (zero? step) [:button.btn.quiet {:on-click #(set-replay inc)} "Replay"])
       [:span.spacer]
       (when (pos? step) [:button.btn {:on-click #(set-step dec)} "Back"])
       (if-not last?
         [:<>
          [:button.btn.quiet {:on-click close} "Skip"]
          [:button.btn.primary {:on-click #(set-step inc)} "Next"]]
         [:button.btn.primary {:on-click close} "Start my Gram"])]]]))
