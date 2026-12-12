(ns emogram.client.journeys
  "Under the Overlay: groups of people whose journeys look alike, and a table of each person's
  shape measures. Both use the people switched on in the Overlay, and its Hide names."
  (:require ["react" :as react]
            [clojure.string :as str]
            [emogram.gram.curve :refer [curve-path]]
            [emogram.gram.geometry :as geo]
            [emogram.client.ui :as ui]
            [emogram.gram.journeys :as j]))

(def ^:private mini (geo/make-geom 320 150 {:l 6 :r 6 :t 8 :b 8}))

(defn- level [v] (str (if (>= v 0) "+" "") (.toFixed v 2)))
(defn- pct [u] (str (js/Math.round (* 100 u)) "%"))

(defn- moment
  "Like \"-0.70, early (30%)\"."
  [{:keys [u v]}]
  (str (level v) ", " (j/timing u) " (" (pct u) ")"))

(defn people-count [n] (str n (if (= 1 n) " person" " people")))

(defn- average-text
  "Like \"On average: lowest -0.70, early (30%); ends +0.40, 1.10 above that lowest point.\""
  [shape]
  (str "On average: lowest " (moment (:low shape)) "; ends " (level (:end shape))
       ", " (.toFixed (:recovery shape) 2) " above that lowest point."))

(def ^:private too-few "Grouping needs at least 3 people with a curve switched on.")
(def ^:private few "With fewer than about 8 people, groups say little: read them as a starting point.")

(defn- mean-path [mean]
  (apply str (map-indexed (fn [i v] (str (if (zero? i) "M" "L")
                                         (.toFixed (geo/x mini (/ (+ i 0.5) j/samples)) 1) " "
                                         (.toFixed (geo/y mini v) 1)))
                          mean)))

(defn group-people
  "Groups of the people with a curve, in k groups (nil for best fit); nil with fewer than 3."
  [with-curves k]
  (j/group (for [p with-curves] {:id (:user-id p) :curve (:curve p)}) k))

(defn group-title
  "Like \"Group 1: Dipped early, then recovered\", for the group at index i."
  [i {:keys [shape]}]
  (str "Group " (inc i) ": " (j/label shape)))

(defn- group-card
  "A group's card. Double-click it, or press its button, to show only this group in the Overlay."
  [{:keys [i group by-id name focused on-show]}]
  (let [{:keys [ids mean shape]} group
        members (map by-id ids)
        title (group-title i group)]
    [:div.card.journey-group {:role "group" :aria-label title :class (when focused "focused")
                              :title "Double-click to show only this group in the Overlay"
                              ;; A double-click would otherwise select the card's words.
                              :on-mouse-down #(when (> (.-detail %) 1) (.preventDefault %))
                              :on-double-click #(on-show i)}
     [:div.row
      [:h3 title]
      [:span.spacer]
      [:button.btn.small {:type "button" :aria-pressed (boolean focused) :on-click #(on-show i)}
       (if focused "Shown in Overlay" "Show in Overlay")]]
     [:svg.journey-mini {:view-box "0 0 320 150" :role "img"
                         :aria-label (str "The curves of " (count ids) " people, with their average as a thick line")}
      [:line.journey-zero {:x1 (:l mini) :x2 (:r mini) :y1 (geo/y mini 0) :y2 (geo/y mini 0)}]
      (for [p members]
        ^{:key (:user-id p)}
        [:path {:d (curve-path (:curve p) mini 60) :fill "none" :stroke (:color p) :stroke-width 2 :opacity 0.55}])
      [:path.journey-mean {:d (mean-path mean)}]]
     [:p.small (str (people-count (count ids)) ": ")
      (interpose ", " (for [p members] ^{:key (:user-id p)} [:strong (name p)]))]
     [:p.small.muted (average-text shape)]]))

(def ^:private columns
  "The shape table's columns: heading, how to sort, and what to show."
  [["Name" nil nil]
   ["Lowest point" (comp :v :low) #(moment (:low %))]
   ["Highest point" (comp :v :high) #(moment (:high %))]
   ["Start → end" :trend #(str (level (:start %)) " → " (level (:end %)))]
   ["Recovered" :recovery #(.toFixed (:recovery %) 2)]
   ["Dips" :dips :dips]
   ["Shape" nil #(j/label %)]])

(defn- shape-table [{:keys [people name]}]
  (let [[sort-col set-sort-col] (react/useState nil)
        rows (cond->> (for [p people :let [s (j/shape (:stickies p))] :when s] [p s])
               sort-col (sort-by (comp (second (columns sort-col)) second)))]
    [:div.tablewrap
     [:table.journey-table
      [:thead
       (into [:tr]
             (for [[i [heading key-fn]] (map-indexed vector columns)]
               ^{:key heading}
               [:th {:aria-sort (if (= i sort-col) "ascending" "none")}
                (if key-fn
                  [:button.th-sort {:type "button" :on-click #(set-sort-col (when (not= i sort-col) i))}
                   heading (when (= i sort-col) " ↑")]
                  heading)]))]
      (into [:tbody]
            (for [[p s] rows]
              ^{:key (:user-id p)}
              (into [:tr [:td [:span.swatch {:style {"--c" (:color p)}}] (name p)]]
                    (for [[heading _ show] (rest columns)] ^{:key heading} [:td.small (show s)]))))]]))

(defn journeys
  "The Journeys section. `people` are those it works from, each with :user-id :color :curve
  :stickies; `groups` come from `group-people`; `name` gives the name to show. `k` is how many
  groups (nil for best fit), changed with `set-k`. `focus` is the index of the group shown
  alone in the Overlay, if any, and `on-show` shows one."
  [{:keys [people groups name k set-k focus on-show]}]
  (let [with-curves (filterv :curve people)
        by-id (into {} (map (juxt :user-id identity)) with-curves)]
    [:section.stack {:aria-labelledby "journeys-title"}
     [:div.row
      [:h2 {:id "journeys-title"} "Journeys"]
      [:span.spacer]
      (when (>= (count with-curves) 3)
        [:label.row.small {:style {:gap 6}} "Groups"
         (into [:select.input {:style {:width "auto"} :value (or k "auto")
                               :on-change #(let [v (.. % -target -value)] (set-k (when (not= v "auto") (js/parseInt v 10))))}
                [:option {:value "auto"} "Best fit"]]
               (for [n (range 1 (min (inc j/max-groups) (count with-curves)))] ^{:key n} [:option {:value n} n]))])]
     [:p.small.muted "Worked out from the shape of each curve, not from what the Stickies say. Curves count as alike when they rise and fall the same way, even if a little earlier or later. Each person's curve runs from their own start to now, so shapes compare even when people mean different periods. It uses the people switched on above. Double-click a group to see only its people in the Overlay."]
     (if groups
       [:div.journey-groups
        (for [[i gr] (map-indexed vector groups)]
          ^{:key (first (:ids gr))} [group-card {:i i :group gr :by-id by-id :name name :focused (= i focus) :on-show on-show}])]
       [:p.muted too-few])
     (when (and groups (< (count with-curves) 8))
       [:p.small.muted few])
     [:h3 "Each person's shape"]
     [:p.small.muted "Click a heading to sort. A dip is a fall of at least 0.25 followed by a rise of at least 0.25. Recovered is how far their feeling at the end is above their lowest point."]
     [shape-table {:people people :name name}]]))

(defn export-item
  "The Export dialog's Journeys item: the groups as cards and each person's shape as a table,
  for the people switched on, in `k` groups (nil for best fit)."
  [{:keys [people k project-name]}]
  {:key "journeys" :label "Journeys" :anon-allowed true :file-base (constantly "journeys")
   :build (fn [anon]
            (let [label #(if anon (:anon-name %) (:display-name %))
                  with-curves (filterv :curve people)
                  by-id (into {} (map (juxt :user-id identity)) with-curves)
                  groups (group-people with-curves k)
                  shapes (for [p people :let [s (j/shape (:stickies p))] :when s] [p s])]
              {:kind :journeys
               :title (str "Journeys: " (people-count (count shapes)))
               :subtitle (str project-name " · "
                              (cond (nil? groups) "Not grouped"
                                    k (str (count groups) " groups, as chosen")
                                    :else (str "Best fit: " (count groups) (if (= 1 (count groups)) " group" " groups")))
                              " · From the shape of each curve, not what the Stickies say · Each runs from that person's own start to now")
               :anon anon :exported-on (ui/today)
               :groups (for [[i {:keys [ids mean shape]}] (map-indexed vector groups)
                             :let [members (map by-id ids)]]
                         {:title (group-title i {:shape shape})
                          :curves (for [p members] {:color (:color p) :pins (:stickies p)})
                          :mean mean
                          :members (str (people-count (count ids)) ": " (str/join ", " (map label members)))
                          :average (average-text shape)})
               :note (cond (nil? groups) too-few (< (count with-curves) 8) few)
               :headings (mapv first columns)
               :rows (for [[p s] shapes]
                       {:label (label p) :color (:color p)
                        :cells (vec (for [[_ _ show] (rest columns)] (str (show s))))})}))})
