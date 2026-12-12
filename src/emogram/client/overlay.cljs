(ns emogram.client.overlay
  "The Overlay: every completed Gram layered, with yellow highlights where many curves pass
  close together, purple stripes on the few places where feelings are furthest apart, and
  optional green and red bands over everyone's highest and lowest moments. Click a highlight to see who is there and what they said, or any dot to read
  that one Sticky."
  (:require ["react" :as react]
            [clojure.string :as str]
            [emogram.client.api :as api]
            [emogram.client.export :refer [export-button]]
            [emogram.client.gram.view :refer [color-picker use-sticky-colors]]
            [emogram.client.journeys :as journeys]
            [emogram.client.router :refer [link]]
            [emogram.client.ui :as ui]
            [emogram.gram.curve :refer [curve-path make-curve]]
            [emogram.gram.geometry :as geo]
            [emogram.gram.palette :refer [color-for interviewee-colors]]
            [emogram.gram.regions :as regions]
            [emogram.gram.sticky-colors :as colors]
            [promesa.core :as p]))

(def ^:private g geo/chart-geom)
(def ^:private W (:W geo/chart))
(def ^:private H (:H geo/chart))
(def ^:private cw (/ (- (:r g) (:l g)) (:cols regions/grid)))
(def ^:private ch (/ (- (:b g) (:t g)) (:rows regions/grid)))

(defn- said [text v style]
  [:p.said {:style style}
   (if (str/blank? text) [:em "(empty Sticky, pin only)"] (str/trim text)) " "
   [:span.mono.small (str (if (>= v 0) "+" "") (.toFixed v 2))]])

(defn- swatch [color] [:span.swatch {:style {"--c" color}}])

(defn- overlay-axes []
  (let [y0 (geo/y g 0)]
    [:g
     (for [i (range 9)] ^{:key i} [:line.grid {:x1 (geo/x g (/ (inc i) 10)) :y1 (:t g) :x2 (geo/x g (/ (inc i) 10)) :y2 (:b g)}])
     (for [v [1 0.5 -0.5 -1]] ^{:key v} [:line.grid {:x1 (:l g) :y1 (geo/y g v) :x2 (:r g) :y2 (geo/y g v)}])
     [:line.axis {:x1 (:l g) :y1 (:t g) :x2 (:l g) :y2 (:b g)}]
     [:line.axis {:x1 (:l g) :y1 y0 :x2 (- (:r g) 8) :y2 y0}]
     [:path.axis-fill {:d (str "M" (:r g) " " y0 " l-11 -6 v12 z")}]
     (for [[v e n] [[1 "🙂" "Happy"] [0 "😐" "Neutral"] [-1 "🙁" "Unhappy"]]]
       ^{:key v} [:text.face {:x (- (:l g) 30) :y (geo/y g v) :text-anchor "middle" :dominant-baseline "central" :aria-label n} e])
     [:text.lab {:x (+ (:l g) 8) :y (+ y0 20)} "Each person's own start"]
     [:text.lab {:x (- (:r g) 12) :y (+ y0 20) :text-anchor "end"} "Now"]]))

(defn- outline
  "SVG path data for the edge of an area."
  [{:keys [cells]}]
  (let [has? (set cells)]
    (apply str
           (for [[j r] cells
                 :let [px (+ (:l g) (* j cw)) py (+ (:t g) (* r ch))]]
             (str (when-not (has? [j (dec r)]) (str "M" px " " py "h" cw))
                  (when-not (has? [j (inc r)]) (str "M" px " " (+ py ch) "h" cw))
                  (when-not (has? [(dec j) r]) (str "M" px " " py "v" ch))
                  (when-not (has? [(inc j) r]) (str "M" (+ px cw) " " py "v" ch)))))))

(defn- sticky-detail [{:keys [person sticky color on-color error name project-id on-close]}]
  (let [{:keys [u v hidden text]} sticky
        where (cond (> v 0.25) "a high point" (< v -0.25) "a low point" :else "around neutral")]
    [:<>
     [:div.row {:style {:gap 8}}
      [swatch (:color person)]
      [:h3 {:style {:margin 0}} (name person)]
      [:span.spacer]
      [:button.btn.quiet.small {:type "button" :on-click on-close} "Close"]]
     [:p.small.muted (str "Starts \"" (if (str/blank? (:start-label person)) "—" (:start-label person)) "\". This Sticky is "
                          where ", about " (js/Math.round (* u 100)) "% of the way from their start to now.")]
     [said text v (colors/css-vars color)]
     [:div.row.small {:style {:gap 8}} "Colour " [color-picker {:value color :on-change on-color}]]
     (when error [:p.error.small {:role "alert"} error])
     (when hidden [:p.small.muted "They hid this note on their Gram."])
     [link {:class "small" :href (str "/r/p/" project-id "/gram/" (:gram-id person))} (str "Open " (name person) "'s Gram")]]))

(defn- in-order
  "The people in an area: highest feeling first for a far-apart place or the highest points,
  lowest first for the lowest points."
  [reg people]
  (let [level #(get (:levels reg) (:user-id %) 0)]
    (case (:kind reg)
      (:apart :peaks) (sort-by #(- (level %)) people)
      :troughs (sort-by level people)
      people)))

(defn- band-kind? [reg] (contains? #{:peaks :troughs} (:kind reg)))

(defn- area-detail
  "What an area covers, under its heading."
  [reg]
  (case (:kind reg)
    :peaks "Each person's highest moment, highest first"
    :troughs "Each person's lowest moment, lowest first"
    (str "About " (js/Math.round (* (:u0 reg) 100)) "–" (js/Math.round (* (:u1 reg) 100))
         "% of the way from each person's start to now")))

(defn- level-text [v] (str (if (>= v 0) "+" "") (.toFixed v 2)))

(defn- region-detail [{:keys [reg people colors on name project-id on-close]}]
  (let [in-area (in-order reg (filter #((:ids reg) (:user-id %)) people))
        shown (filter #(on (:user-id %)) in-area)
        off (remove #(on (:user-id %)) in-area)
        total (count (filter #(on (:user-id %)) people))
        apart (= :apart (:kind reg))
        ranked (regions/ranked-kinds (:kind reg))]
    [:<>
     [:h3 (regions/area-title reg (count shown) total)]
     [:p.small.muted (str (area-detail reg) ". "
                          (when apart (str "Highest and lowest are " (regions/gap-text reg) ". Highest feeling first, with each person's average here. ")))
      [:button.btn.quiet.small {:type "button" :on-click on-close} "Close"]]
     (for [p shown
           :let [near (regions/pins-near reg (:user-id p) (:stickies p))]]
       ^{:key (:user-id p)}
       [:div.who
        [:div.row {:style {:gap 8}}
         [swatch (:color p)]
         [:strong (name p)]
         (when ranked [:span.mono.small (level-text (get (:levels reg) (:user-id p) 0))])
         [:span.small.muted (str "starts \"" (if (str/blank? (:start-label p)) "—" (:start-label p)) "\"")]
         [link {:class "small" :href (str "/r/p/" project-id "/gram/" (:gram-id p))} "Open Gram"]]
        (if (seq near)
          (for [s near] ^{:key (:id s)} [said (:text s) (:v s) (colors/css-vars (get-in colors [(:gram-id p) (:id s)]))])
          [:p.small.muted [:em (if apart "No Sticky in this stretch. Only their curve." "No Sticky here. Only their curve passes through.")]])])
     (when (seq off) [:p.small.muted (str "Switched off: " (str/join ", " (map name off)))])]))

(defn- export-highlights
  "Each highlighted area for the export, numbered in order: who is there and the Stickies they
  left near it, including notes they hid. A Gram showing pins only lists no notes."
  [shown-regions visible colors anon]
  (vec (map-indexed
        (fn [i reg]
          (let [here (in-order reg (filterv #((:ids reg) (:user-id %)) visible))]
            {:n (inc i)
             :kind (:kind reg)
             :title (regions/area-title reg (count here) (count visible))
             :detail (str (area-detail reg) (when (= :apart (:kind reg)) (str " · " (regions/gap-text reg))))
             :people (for [p here]
                       {:label (str (if anon (:anon-name p) (:display-name p))
                                    (when (regions/ranked-kinds (:kind reg)) (str " " (level-text (get (:levels reg) (:user-id p) 0)))))
                        :color (:color p)
                        :notes (if (:pins-only p)
                                 []
                                 (for [s (sort-by :u (regions/pins-near reg (:user-id p) (:stickies p)))
                                       :when (not (str/blank? (:text s)))]
                                   {:text (:text s) :color (get-in colors [(:gram-id p) (:id s)])}))})}))
        shown-regions)))

(defn overlay [{:keys [project grams]}]
  (let [{project-id :id project-name :name primer :primer} project
        base (react/useMemo (fn [] (vec (map-indexed (fn [i gr] (assoc gr :anon-name (str "Interviewee " (inc i))
                                                                        :curve (make-curve (:stickies gr))))
                                                     grams)))
                            #js [grams])
        ;; Each person's colour, as the Researcher chose it on this page since it loaded.
        [chosen set-chosen] (react/useState {})
        [person-error set-person-error] (react/useState nil)
        people (mapv #(let [i (get chosen (:user-id %) (:color-index %))] (assoc % :color-index i :color (color-for i))) base)
        recolour-person (fn [user-id before i]
                          (set-chosen #(assoc % user-id i))
                          (set-person-error nil)
                          (p/let [{:keys [ok body]} (api/send! :put (str "/api/projects/" project-id "/people/" user-id "/color") {:color-index i})]
                            (when-not ok
                              (set-chosen #(assoc % user-id before))
                              (set-person-error (or (:error body) "Couldn't save the colour.")))))
        [on set-on] (react/useState (fn [] (set (map :user-id people))))
        [threshold set-threshold] (react/useState (min 4 (max 2 (js/Math.ceil (* (count people) 0.6)))))
        [closeness set-closeness] (react/useState "close")
        [apart-on set-apart-on] (react/useState true)
        [peaks-on set-peaks-on] (react/useState false)
        [troughs-on set-troughs-on] (react/useState false)
        [anon set-anon] (react/useState false)
        [groups-k set-groups-k] (react/useState nil)
        ;; A Journeys group shown alone: {:n index :base the people switched on before}.
        [focus set-focus] (react/useState nil)
        top-ref (react/useRef nil)
        panel-ref (react/useRef nil)
        ;; While an area is open its highlights are frozen, so switching people off only changes the list.
        [open set-open] (react/useState nil)
        ;; Or a single Sticky, picked by clicking its pin. Works anywhere, highlighted or not.
        [pick set-pick] (react/useState nil)
        [colors recolour color-error] (use-sticky-colors project-id (into {} (for [gr grams] [(:gram-id gr) (into {} (:sticky-colors gr))])))
        visible (filterv #(on (:user-id %)) people)
        with-curves (filterv :curve visible)
        max-thr (max 2 (count with-curves))
        thr (min threshold max-thr)
        live (react/useMemo (fn []
                              (let [curves (for [p with-curves] {:id (:user-id p) :curve (:curve p)})
                                    bands (when (or peaks-on troughs-on)
                                            (filter #(if (= :peaks (:kind %)) peaks-on troughs-on)
                                                    (regions/compute-extremes (for [p visible] {:id (:user-id p) :pins (:stickies p)}) {})))]
                                ;; The bands come last, so a click inside a smaller area opens that area.
                                (-> (if (>= (count curves) 2)
                                      (into (mapv #(assoc % :kind :close)
                                                  (regions/compute-regions curves {:threshold thr :closeness (regions/closeness closeness)}))
                                            (when apart-on (regions/compute-furthest curves {})))
                                      [])
                                    (into bands))))
                            #js [base on thr closeness apart-on peaks-on troughs-on])
        shown-regions (or (:regions open) live)
        sel (when open (nth (:regions open) (:index open)))
        name (fn [p] (if anon (:anon-name p) (:display-name p)))
        ;; Journeys works from everyone switched on before a group was shown, so the groups
        ;; stay put while the Researcher steps through them.
        journey-people (if focus (filterv #((:base focus) (:user-id %)) people) visible)
        groups (react/useMemo #(journeys/group-people (filterv :curve journey-people) groups-k)
                              #js [base (if focus (:base focus) on) groups-k])
        show-group (fn [i]
                     (set-focus {:n i :base (or (:base focus) on)})
                     (set-on (set (:ids (nth groups i))))
                     (set-open nil)
                     (set-pick nil)
                     (some-> (.-current top-ref) (.scrollIntoView #js {:behavior "smooth" :block "start"})))
        show-everyone (fn []
                        (when focus (set-on (:base focus)))
                        (set-focus nil)
                        (set-open nil))
        on-chart-click (fn [^js e]
                         (let [rect (.getBoundingClientRect (.-currentTarget e))
                               px (* (/ (- (.-clientX e) (.-left rect)) (.-width rect)) W)
                               py (* (/ (- (.-clientY e) (.-top rect)) (.-height rect)) H)
                               j (js/Math.floor (/ (- px (:l g)) cw))
                               r (js/Math.floor (/ (- py (:t g)) ch))
                               [best] (reduce (fn [[best best-d] [i reg]]
                                                (reduce (fn [[best best-d] [a b]]
                                                          (let [d (js/Math.hypot (- a j) (/ (* (- b r) ch) cw))]
                                                            (if (< d best-d) [i d] [best best-d])))
                                                        [best best-d] (:cells reg)))
                                              [nil 2.5] (map-indexed vector shown-regions))]
                           (set-open (when best {:regions shown-regions :index best}))
                           (set-pick nil)))
        pick-sticky (fn [user-id sticky-id]
                      (set-open nil)
                      (set-pick #(if (= % [user-id sticky-id]) nil [user-id sticky-id])))
        picked (when-let [[user-id sticky-id] pick]
                 (when-let [person (some #(when (and (= user-id (:user-id %)) (on user-id)) %) people)]
                   (when-let [sticky (some #(when (= sticky-id (:id %)) %) (:stickies person))]
                     {:person person :sticky sticky})))
        exportables (into [{:key "overlay" :label "Overlay with highlights" :anon-allowed true
                            :file-base (constantly "overlay")
                            :build (fn [a]
                                     {:kind :overlay
                                      :title (str "Overlay: " (count with-curves) " Gram" (when (not= 1 (count with-curves)) "s"))
                                      :subtitle (str project-name " · Yellow: at least " thr " people " closeness
                                                     (when apart-on (str " · Purple stripes: the " regions/most-apart " places feelings are furthest apart"))
                                                     (when peaks-on " · Green band: each person's highest moment")
                                                     (when troughs-on " · Red band: each person's lowest moment")
                                                     " · Each Gram runs from that person's own start to now")
                                      :anon a :exported-on (ui/today)
                                      :legend (for [p with-curves] {:label (if a (:anon-name p) (:display-name p)) :color (:color p)
                                                                    :start (if (str/blank? (:start-label p)) "—" (:start-label p))})
                                      :curves (for [p with-curves] {:color (:color p) :pins (:stickies p)})
                                      ;; Highs and lows first, then furthest apart, then alike.
                                      :regions (regions/report-order shown-regions) :grid regions/grid
                                      :highlights (export-highlights (regions/report-order shown-regions) with-curves colors a)})}
                           (journeys/export-item {:people journey-people :k groups-k :project-name project-name})]
                          (for [p people]
                            {:key (:user-id p) :label (str (:display-name p) "'s Gram") :anon-allowed true
                             :file-base (fn [a] (str (if a (:anon-name p) (:display-name p)) " gram"))
                             :build (fn [a]
                                      {:kind :gram :title (str (if a (:anon-name p) (:display-name p)) "'s Gram")
                                       :subtitle (str project-name " · Starts: \"" (if (str/blank? (:start-label p)) "—" (:start-label p)) "\"")
                                       :anon a :exported-on (ui/today) :primer primer :start-label (:start-label p)
                                       :stickies (:stickies p) :curve-on (:curve-on p) :pins-only (:pins-only p)
                                       :color (:color p) :sticky-colors (get colors (:gram-id p))})}))]
    ;; The panel sits below the chart: bring an area or Sticky that's just been picked into view.
    (react/useEffect (fn []
                       (when (or open pick)
                         (some-> (.-current panel-ref) (.scrollIntoView #js {:behavior "smooth" :block "nearest"})))
                       js/undefined)
                     #js [open pick])
    (if (empty? people)
      [:p.muted "No completed Grams yet. A Gram appears here once its Interviewee presses \"I'm done\"."]
      [:div.stack
       (into [:div.row {:ref top-ref :style {:scroll-margin-top 16}}]
             (for [p people]
               ^{:key (:user-id p)}
               [:button.person {:type "button" :aria-pressed (boolean (on (:user-id p))) :style {"--c" (:color p)}
                                :on-click (fn []
                                            (set-focus nil)
                                            (set-on (fn [s] (if (s (:user-id p)) (disj s (:user-id p)) (conj s (:user-id p))))))}
                [:span.sw] (name p) (when-not (:curve p) [:span.small.muted " (too few Stickies)"])]))
       [:details.small
        [:summary "Change colours"]
        (into [:div.stack {:style {:margin-top 8 :gap 6}}]
              (for [p people]
                ^{:key (:user-id p)}
                [:div.row {:style {:gap 10}}
                 [:span.person-name (name p)]
                 (into [:div.swatch-row {:role "radiogroup" :aria-label (str "Colour for " (name p))}]
                       (for [[i c] (map-indexed vector interviewee-colors)]
                         ^{:key i}
                         [:button.person-swatch {:type "button" :role "radio" :aria-checked (= i (:color-index p))
                                                 :aria-label (str "Colour " (inc i)) :style {"--c" c}
                                                 :on-click #(when (not= i (:color-index p))
                                                              (recolour-person (:user-id p) (:color-index p) i))}]))]))
        (when person-error [:p.error.small {:role "alert"} person-error])]
       [:div.row.small
        [:label.row {:style {:gap 6}} "Highlight where at least " [:strong thr] " people"
         [:input {:type "range" :min 2 :max max-thr :value thr
                  :on-change #(do (set-threshold (js/Number (.. % -target -value))) (set-open nil))}]]
        [:label.row {:style {:gap 6}} "are"
         (into [:select.input {:style {:width "auto"} :value closeness
                               :on-change #(do (set-closeness (.. % -target -value)) (set-open nil))}]
               (for [[k] regions/closeness-options] ^{:key k} [:option {:value k} k]))]
        [:label.check {:style {:align-items "center"}}
         [:input {:type "checkbox" :checked apart-on :on-change #(do (set-apart-on (.. % -target -checked)) (set-open nil))}]
         [:span.apart-key {:aria-hidden "true"}] (str " Stripe the " regions/most-apart " places feelings are furthest apart")]
        [:label.check {:style {:align-items "center"}}
         [:input {:type "checkbox" :checked peaks-on :on-change #(do (set-peaks-on (.. % -target -checked)) (set-open nil))}]
         [:span.band-key.peaks {:aria-hidden "true"}] " Band everyone's highest point"]
        [:label.check {:style {:align-items "center"}}
         [:input {:type "checkbox" :checked troughs-on :on-change #(do (set-troughs-on (.. % -target -checked)) (set-open nil))}]
         [:span.band-key.troughs {:aria-hidden "true"}] " Band everyone's lowest point"]
        [:span.spacer]
        [:label.check {:style {:align-items "center"}}
         [:input {:type "checkbox" :checked anon :on-change #(set-anon (.. % -target -checked))}] " Hide names"]
        [export-button {:items exportables}]]

       (when-let [{:keys [n]} (when (and focus (< (:n focus) (count groups))) focus)]
         (let [gr (nth groups n)]
           [:div.group-bar {:role "region" :aria-label "Group shown"}
            [:span "Showing only " [:strong (journeys/group-title n gr)] " · "
             (journeys/people-count (count (:ids gr)))]
            [:span.spacer]
            (when (pos? n)
              [:button.btn.small {:type "button" :on-click #(show-group (dec n))} (str "← Group " n)])
            (when (< n (dec (count groups)))
              [:button.btn.small {:type "button" :on-click #(show-group (inc n))} (str "Group " (+ n 2) " →")])
            [:button.btn.small.primary {:type "button" :on-click show-everyone} "Show everyone"]]))
       [:div.ov-grid
        [:div.board.ov-board
         [:svg.board-svg {:view-box (str "0 0 " W " " H) :on-click on-chart-click :role "img" :aria-label "Overlay of completed Grams"}
          [:defs
           [:pattern {:id "apart-hatch" :width 8 :height 8 :pattern-units "userSpaceOnUse" :pattern-transform "rotate(45)"}
            [:rect.apart-bg {:width 8 :height 8}]
            [:rect.apart-stripe {:width 3 :height 8}]]
           (for [k ["peaks" "troughs"]]
             ^{:key k}
             [:pattern {:id (str k "-hatch") :width 8 :height 8 :pattern-units "userSpaceOnUse"}
              [:rect {:class (str k "-bg") :width 8 :height 8}]
              [:rect {:class (str k "-stripe") :width 8 :height 3}]])]
          [overlay-axes]
          ;; Bands first, under the other areas
          (for [[i reg] (sort-by (comp not band-kind? second) (map-indexed vector shown-regions))
                [j r] (:cells reg)]
            ^{:key (str i "-" j "-" r)} [:rect {:class (case (:kind reg) :apart "apart" :peaks "peaks" :troughs "troughs" "hot") :x (+ (:l g) (* j cw)) :y (+ (:t g) (* r ch)) :width (+ cw 0.4) :height (+ ch 0.4)}])
          (when sel [:path.sel-edge {:d (outline sel)}])
          (for [p visible]
            ^{:key (:user-id p)}
            [:g {:opacity (if (or (and sel (not ((:ids sel) (:user-id p))))
                                  (and picked (not= (:user-id p) (get-in picked [:person :user-id]))))
                            0.2 1)}
             (when-let [c (:curve p)]
               [:path {:d (curve-path c g) :fill "none" :stroke (:color p) :stroke-width 3 :stroke-linecap "round"}])
             (for [s (:stickies p)
                   :let [is-picked (and picked (= (:id s) (get-in picked [:sticky :id])) (= (:user-id p) (get-in picked [:person :user-id])))
                         label (str (name p) ": " (if (str/blank? (:text s)) "(empty Sticky)" (str/trim (:text s))))
                         cx (geo/x g (:u s)) cy (geo/y g (:v s))
                         pick! #(pick-sticky (:user-id p) (:id s))]]
               ^{:key (:id s)}
               [:g.ov-pin {:role "button" :tab-index 0 :aria-label label :aria-pressed (boolean is-picked)
                           :on-click (fn [^js e] (.stopPropagation e) (pick!))
                           :on-key-down (fn [^js e] (when (#{"Enter" " "} (.-key e)) (.preventDefault e) (pick!)))}
                [:title label]
                [:circle {:cx cx :cy cy :r 11 :fill "transparent"}]
                (when is-picked [:circle.ov-pin-ring {:cx cx :cy cy :r 10 :stroke (:color p)}])
                [:circle {:cx cx :cy cy :r (if is-picked 6.5 4.5) :fill (:color p)}]])])]]

        [:aside.card.ov-panel {:aria-live "polite" :ref panel-ref}
         (cond
           picked
           (let [{:keys [person sticky]} picked
                 color (get-in colors [(:gram-id person) (:id sticky)] colors/default-color)]
             [sticky-detail {:person person :sticky sticky :color color
                             :on-color #(recolour (:gram-id person) (:id sticky) %)
                             :error color-error :name name :project-id project-id :on-close #(set-pick nil)}])

           (not sel)
           [:<>
            (let [{close :close far :apart} (group-by :kind shown-regions)
                  bands (set (keep #(#{:peaks :troughs} (:kind %)) shown-regions))
                  n (fn [k one many] (str k " " (if (= 1 k) one many)))]
              [:h3 (if (empty? shown-regions)
                     "No highlighted areas"
                     (str/join ", " (cond-> []
                                      (seq close) (conj (n (count close) "area close together" "areas close together"))
                                      (seq far) (conj (if (seq close)
                                                        (str (count far) " furthest apart")
                                                        (n (count far) "place furthest apart" "places furthest apart")))
                                      (= bands #{:peaks :troughs}) (conj "highest and lowest points")
                                      (= bands #{:peaks}) (conj "highest points")
                                      (= bands #{:troughs}) (conj "lowest points"))))])
            [:p.small.muted
             (cond
               (seq shown-regions) (str (when (seq (remove band-kind? shown-regions))
                                          "Click a yellow area to see who feels alike there, or a purple striped one, where the highest and lowest feelings are furthest apart, to see who feels what, highest first. ")
                                        (when (some band-kind? shown-regions)
                                          "Click the green band for each person's highest moment, or the red band for their lowest, with the Sticky there. ")
                                        "Click any dot to read that one Sticky.")
               (< (count with-curves) 2) "Highlights appear once at least two people with a curve are switched on. Click any dot to read its Sticky."
               :else (str "No spot has " thr " or more curves close together"
                          (when apart-on (str ", and nowhere are feelings " regions/min-gap " or more apart"))
                          ". Lower the number or choose \"roughly together\". Click any dot to read its Sticky."))]]

           :else
           [region-detail {:reg sel :people people :colors colors :on on :name name :project-id project-id :on-close #(set-open nil)}])]]
       [journeys/journeys {:people journey-people :groups groups :name name :k groups-k
                           :set-k (fn [k] (show-everyone) (set-groups-k k))
                           :focus (:n focus) :on-show show-group}]])))
