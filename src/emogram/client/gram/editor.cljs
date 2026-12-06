(ns emogram.client.gram.editor
  "The Interviewee's Gram: place Stickies, draw the curve, autosave, and I'm done. The parts
  any editable Gram needs are public, for the Retrogram's editor too."
  (:require ["react" :as react]
            [emogram.client.api :as api]
            [emogram.client.export :refer [export-button]]
            [emogram.client.gram.board :refer [board]]
            [emogram.client.gram.fit :refer [size-to-fit]]
            [emogram.client.gram.walkthrough :refer [walkthrough]]
            [emogram.client.ui :as ui :refer [field]]
            [emogram.gram.doc :refer [max-stickies]]
            [emogram.gram.geometry :as geo]
            [clojure.string :as str]
            [promesa.core :as p]))

(defn- new-id [] (subs (str (random-uuid)) 0 36))

(defn use-autosave
  "PUTs the doc to `save-path` 700 ms after the last change, retrying every 4 s if it fails.
  Returns [save-state flush], where (flush) is a promise of true once everything is saved."
  [save-path doc]
  (let [[save set-save] (react/useState :saved)
        doc-ref (react/useRef doc)
        version (react/useRef 0)
        saved (react/useRef 0)
        first-run (react/useRef true)
        retry (react/useRef nil)
        flush-ref (react/useRef nil)]
    (set! (.-current doc-ref) doc)
    (set! (.-current flush-ref)
          (fn flush []
            (let [v (.-current version)]
              (if (= v (.-current saved))
                (p/resolved true)
                (do (set-save :saving)
                    (p/let [{:keys [ok]} (api/request :put save-path (.-current doc-ref))]
                      (if ok
                        (do (set! (.-current saved) (max (.-current saved) v))
                            (set-save (if (= (.-current version) (.-current saved)) :saved :pending))
                            true)
                        (do (set-save :error)
                            (js/clearTimeout (.-current retry))
                            (set! (.-current retry) (js/setTimeout #((.-current flush-ref)) 4000))
                            false))))))))
    (react/useEffect
     (fn []
       (if (.-current first-run)
         (do (set! (.-current first-run) false) js/undefined)
         (do (set! (.-current version) (inc (.-current version)))
             (set-save :pending)
             (let [t (js/setTimeout #((.-current flush-ref)) 700)]
               #(js/clearTimeout t)))))
     #js [doc])
    (react/useEffect
     (fn []
       (let [warn (fn [^js e] (when (not= (.-current version) (.-current saved)) (.preventDefault e)))]
         (.addEventListener js/window "beforeunload" warn)
         #(.removeEventListener js/window "beforeunload" warn)))
     #js [])
    [save #((.-current flush-ref))]))

(defn save-status [save]
  [:span {:class ["small" (if (= save :error) "error" "muted")] :role "status"}
   (case save :saved "All changes saved" :error "Couldn't save. Retrying…" "Saving…")])

(defn add-sticky-source
  "＋ Sticky: drag it onto the chart, or press it to add one after the last note."
  [{:keys [to-chart-ref create add-next]}]
  (let [src (react/useRef nil)
        end-drag! (fn [] (some-> (.-current src) :ghost .remove) (set! (.-current src) nil))]
    [:div.source
     {:role "button" :tab-index 0
      :aria-label "Add a Sticky. Drag it onto the chart, or press to add one."
      :on-pointer-down (fn [^js e]
                         (when (<= (.-button e) 0)
                           (set! (.-current src) {:x0 (.-clientX e) :y0 (.-clientY e) :moved false})
                           (.setPointerCapture (.-currentTarget e) (.-pointerId e))
                           (.preventDefault e)))
      :on-pointer-move (fn [^js e]
                         (when-let [{:keys [x0 y0 moved ghost]} (.-current src)]
                           (when (or moved (>= (js/Math.hypot (- (.-clientX e) x0) (- (.-clientY e) y0)) 6))
                             (let [ghost (or ghost (let [el (.createElement js/document "div")]
                                                     (set! (.-className el) "ghost")
                                                     (.append js/document.body el)
                                                     el))]
                               (set! (.-current src) (assoc (.-current src) :moved true :ghost ghost))
                               (set! (.. ghost -style -left) (str (.-clientX e) "px"))
                               (set! (.. ghost -style -top) (str (- (.-clientY e) 60) "px"))))))
      :on-pointer-up (fn [^js e]
                       (when-let [{:keys [moved]} (.-current src)]
                         (end-drag!)
                         (if-not moved
                           (add-next)
                           (when-let [{:keys [u v]} ((.-current to-chart-ref) (.-clientX e) (.-clientY e))]
                             (create u v)))))
      :on-pointer-cancel end-drag!
      :on-key-down (fn [^js e] (when (#{"Enter" " "} (.-key e)) (.preventDefault e) (add-next)))}
     "＋ Sticky"]))

(defn use-sticky-edit
  "Adding, moving, hiding and deleting the doc's Stickies. Returns {:edit (for the board,
  nil when not `editable`) :create :add-next :hidden-count :show-hidden}."
  [{:keys [stickies]} set-doc editable selected-id set-selected-id]
  (let [set-stickies (fn [f] (set-doc #(update % :stickies (comp vec f))))
        update-one (fn [id f] (set-stickies (fn [all] (map #(if (= id (:id %)) (f %) %) all))))
        top-z (inc (reduce max 0 (map :z stickies)))
        create (fn [u v]
                 (when (< (count stickies) max-stickies)
                   (let [{:keys [w h]} geo/default-sticky
                         s (merge {:id (new-id) :u u :v v :text "" :w w :h h :hidden false :z top-z}
                                  (geo/default-offset u v w h))]
                     (set-stickies #(conj (vec %) s))
                     (set-selected-id (:id s)))))]
    {:create create
     :add-next #(create (min 1 (+ (reduce max -0.12 (map :u stickies)) 0.12)) 0)
     :hidden-count (count (filter #(and (:hidden %) (not (str/blank? (:text %)))) stickies))
     :show-hidden (fn [] (set-stickies (fn [all] (map #(assoc % :hidden false) all))))
     :edit (when editable
             {:selected-id selected-id
              :select (fn [id]
                        (when id (update-one id #(assoc % :z top-z)))
                        (set-selected-id id))
              :update (fn [id patch] (update-one id #(merge % patch)))
              :create create
              :remove (fn [id] (set-stickies (fn [all] (remove #(= id (:id %)) all))) (set-selected-id nil))
              :hide (fn [id] (update-one id #(assoc % :hidden true)) (set-selected-id nil))
              :fit-to-text (fn [id scale]
                             (when-let [s (some #(when (= id (:id %)) %) stickies)]
                               (let [size (size-to-fit (:text s) s {:max-w (min 560 (- (:W geo/chart) 8))
                                                                    :max-h (min 460 (- (:H geo/chart) 8))} scale)]
                                 (update-one id #(merge % size)))))})}))

(defn primer-box
  "The prompt above the chart, which folds away: `eyebrow` names it, `badge` shows when
  it's deleted."
  [{:keys [eyebrow badge text]}]
  (let [[open set-open] (react/useState true)]
    [:div {:class ["primer" (when-not open "closed")]}
     [:div.row.primer-head [:span.eyebrow eyebrow] [:span.spacer]
      [:button.btn.small.primer-toggle {:type "button" :aria-expanded open :on-click #(set-open not)}
       (if open "Hide Primer" "Show Primer") [:svg.chev {:view-box "0 0 16 16" :width 14 :height 14 :aria-hidden "true"}
        [:path {:d (if open "M3 10l5-5 5 5" "M3 6l5 5 5-5") :fill "none" :stroke "currentColor" :stroke-width 2
                :stroke-linecap "round" :stroke-linejoin "round"}]]]]
     (when open
       [:<> [:div badge] [:p text]])]))

(defn sticky-tools
  "The toolbar's Sticky and curve buttons."
  [{:keys [doc set-doc set-draw-key to-chart-ref create add-next hidden-count show-hidden]}]
  [:<>
   [add-sticky-source {:to-chart-ref to-chart-ref :create create :add-next add-next}]
   (if (:curve-on doc)
     [:<>
      [:span.small.muted "The curve updates as you go."]
      [:button.btn.quiet.small {:on-click #(set-doc (fn [d] (assoc d :curve-on false)))} "Remove curve"]]
     [:button.btn.primary {:on-click (fn [] (set-doc #(assoc % :curve-on true)) (set-draw-key inc))} "Draw my curve"])
   (when (pos? hidden-count)
     [:button.btn {:on-click show-hidden} (str "Show hidden notes (" hidden-count ")")])
   [:button.btn {:aria-pressed (boolean (:pins-only doc)) :on-click #(set-doc (fn [d] (update d :pins-only not)))} "Pins only"]])

(def edit-hint
  [:p.hint.small.muted
   [:strong "Click or tap"] " an empty spot to add a Sticky. " [:strong "Drag the pin"] " to change when and how you felt. "
   [:strong "Drag the note"] " to move it out of the way. Drag its corner to resize. Higher means happier."])

(defn export-doc
  "The doc as an export shows it: hiding only tidies the screen, so every note is shown."
  [doc]
  (update doc :stickies (fn [all] (mapv #(assoc % :hidden false) all))))

(defn- leave-project [{:keys [project-id project-name]}]
  (let [[pending set-pending] (react/useState false)]
    [:details.leave
     [:summary.small.muted "Delete my Gram and leave this Project"]
     [:div.stack.small {:style {:margin-top 8}}
      [:p "This deletes your Gram and takes you out of \"" project-name "\". It can't be undone. Copies the Researcher has already exported aren't affected."]
      [:div [:button.btn.danger.small
             {:disabled pending
              :on-click (fn []
                          (set-pending true)
                          (p/let [{:keys [ok body]} (api/send! :delete (str "/api/my/projects/" project-id))]
                            (if ok (api/follow! body) (set-pending false))))}
             "Delete my Gram and leave"]]]]))

(defn editor [{:keys [project researcher-name gram show-walkthrough]}]
  (let [{project-id :id project-name :name primer :primer} project
        [doc set-doc] (react/useState (select-keys gram [:start-label :stickies :curve-on :pins-only]))
        [status set-status] (react/useState (:status gram))
        [selected-id set-selected-id] (react/useState nil)
        [draw-key set-draw-key] (react/useState 0)
        [showing-walkthrough set-walkthrough] (react/useState show-walkthrough)
        [pending set-pending] (react/useState false)
        to-chart-ref (react/useRef nil)
        [save flush] (use-autosave (str "/api/grams/" project-id) doc)
        editable (= "draft" status)
        {:keys [edit create add-next hidden-count show-hidden]} (use-sticky-edit doc set-doc editable selected-id set-selected-id)
        finish (fn []
                 (set-selected-id nil)
                 (p/let [all-saved (flush)]
                   (when all-saved
                     (set-pending true)
                     (p/let [{:keys [ok]} (api/send! :post (str "/api/my/projects/" project-id "/done"))]
                       (set-pending false)
                       (when ok (set-status "done"))))))
        reopen (fn []
                 (set-pending true)
                 (p/let [{:keys [ok]} (api/send! :post (str "/api/my/projects/" project-id "/reopen"))]
                   (set-pending false)
                   (when ok (set-status "draft"))))
        export [export-button
                {:items [{:key "mine" :label "My Gram" :anon-allowed false
                          :file-base (constantly "my-gram")
                          :build (fn [_]
                                   (merge {:kind :gram :title "My Gram"
                                           :subtitle (str project-name " · Starts: \"" (if (seq (:start-label doc)) (:start-label doc) "—") "\"")
                                           :anon false :exported-on (ui/today) :primer primer :color "#2346a8"}
                                          (export-doc doc)))}]}]
        tools {:doc doc :set-doc set-doc :set-draw-key set-draw-key :to-chart-ref to-chart-ref :create create
               :add-next add-next :hidden-count hidden-count :show-hidden show-hidden}]
    [:div.stack.editor
     [primer-box {:eyebrow (str "Primer · " project-name) :text primer
                  :badge [ui/expiry-badge {:expires-at (:expires-at project) :subject "This Project and your Gram are deleted"}]}]

     (if (= "done" status)
       [:div.notice.row
        [:span "You've finished. " researcher-name " can now see your Gram."]
        [:span.spacer]
        export
        [:button.btn.small {:disabled pending :on-click reopen} "Edit again"]]
       [:div.toolbar.row
        [sticky-tools tools]
        [:span.spacer]
        [save-status save]
        [:button.btn.quiet {:on-click #(set-walkthrough true)} "How it works"]
        export
        [:button.btn.primary {:disabled pending :on-click finish} (if pending "Finishing…" "I'm done")]])

     (when editable edit-hint)

     [:p.rotate-hint.notice.small "On a phone, turn it sideways to see your whole Gram."]
     [:div.board-scroll
      [board (assoc doc :edit edit :draw-key draw-key :label "Your Gram" :to-chart-ref to-chart-ref)]]

     [field {:class "field start-field" :label "Where your journey starts" :hint "This labels the left edge of your Gram. The right edge is now."}
      [:input {:value (:start-label doc) :max-length 200 :disabled (not editable)
               :placeholder "For example \"When I joined, March 2023\""
               :on-change #(let [v (.. % -target -value)] (set-doc (fn [d] (assoc d :start-label v))))}]]

     [leave-project {:project-id project-id :project-name project-name}]

     (when showing-walkthrough
       [walkthrough {:on-close (fn []
                                 (set-walkthrough false)
                                 (when show-walkthrough
                                   (api/send! :post (str "/api/my/projects/" project-id "/walkthrough-seen"))))}])]))
